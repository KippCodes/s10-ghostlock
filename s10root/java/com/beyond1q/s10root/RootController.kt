package com.beyond1q.s10root

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FileReader
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class RootState { IDLE, RUNNING, SUCCESS, FAILED }

data class GrantRow(
    val uid: Int,
    val label: String,
    val pkg: String,
    val detail: String,
)

class RootController(private val context: Context) {
    companion object {
        private const val RUN_LOG_NAME = "s10root-run.log"
        private const val PAYLOAD_ASSET = "payload.zip"
        private const val SHIZUKU_PERMISSION_REQUEST = 43499
        private const val STORE_DIR = "/sdcard/.s10root-su"
        private const val APP_PID_FILE = "/sdcard/.s10root-app.pid"
        private const val ROOT_PID_PREFIX = "[+] root daemon pid: "
        private const val SU_BIN = "/system_ext/bin/su"
        private const val SU_BIN_FALLBACK = "/system/bin/su"
        // DEFEX blocks /system/bin/reboot from the kernel domain, so set the
        // Android powerctl property in the shell domain instead.
        private const val REBOOT_COMMAND =
            "/vendor/bin/toybox_vendor runcon u:r:shell:s0 " +
                "/system/bin/setprop sys.powerctl reboot"
        private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private data class Target(val model: String, val build: String, val kernel: String)
        private val SUPPORTED_TARGETS = listOf(
            Target("SM-G973U1", "G973U1UEU9IXE1", "4.14.190-25741239-abG973U1UEU9IXE1"),
            Target("SM-G973U1", "G973U1UEU9IXJ1", "4.14.190-25741239-abG973U1UEU9IXJ1"),
            Target("SM-G973U", "G973USQU9IXE2", "4.14.190-25741239-abG973USQU9IXE2"),
            Target("SM-G970U", "G970USQU9IXE2", "4.14.190-25741239-abG970USQU9IXE2"),
        )
        private const val MAX_LOG_LINES = 4000
        private val GRANTS_FILE = File("$STORE_DIR/grants.db")
    }

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "s10root-worker").apply { isDaemon = true }
    }
    private val logBuffer = StringBuilder()
    private val logFileLock = Any()
    private var logFileOut: FileOutputStream? = null

    var rootState by mutableStateOf(RootState.IDLE)
        private set
    var currentStage by mutableStateOf("")
        private set
    @Volatile
    var flowActive: Boolean = false
        private set
    var rootActive by mutableStateOf(false)
        private set
    val isRootActive: Boolean get() = rootActive || rootState == RootState.SUCCESS
    var rootPid by mutableStateOf("")
        private set
    var permissionRequestPending: Boolean = false
        private set
    var rebootInFlight by mutableStateOf(false)
        private set
    var keepScreenOn by mutableStateOf(false)
        private set
    var shizukuConnected by mutableStateOf(false)
        private set
    var shizukuUid by mutableStateOf(-1)
        private set
    var commandRunning by mutableStateOf(false)
        private set
    var terminalOutput by mutableStateOf("")
        private set
    var grants by mutableStateOf<List<GrantRow>>(emptyList())
        private set
    val logLines = mutableStateListOf<String>()

    private var shellServiceArgs: Shizuku.UserServiceArgs? = null
    private var shellService: IS10RootShell? = null
    private var shellServiceBound = false
    private var stagedPayload: File? = null
    private var started = false

    val deviceModel: String get() = Build.MODEL
    val androidRelease: String get() = Build.VERSION.RELEASE
    val displayBuild: String
        get() = Build.DISPLAY?.takeIf { it.isNotBlank() } ?: "unknown"
    val kernelRelease: String by lazy { readKernelRelease() }
    val supported: Boolean get() = targetMismatch() == null

    private val binderListener = Shizuku.OnBinderReceivedListener {
        appendLog("[app] Shizuku binder ready uid=${safeShizukuUid()}")
        ui.post { updateShizukuUi() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        appendLog("[!] Shizuku binder dead")
        ui.post { updateShizukuUi() }
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode != SHIZUKU_PERMISSION_REQUEST) return@OnRequestPermissionResultListener
        ui.post {
            permissionRequestPending = false
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                appendLog("[+] Shizuku permission granted")
                beginShellRun()
            } else {
                appendLog("[-] Shizuku shell permission denied")
                flowActive = false
                keepScreenOn = false
                rootState = RootState.FAILED
            }
        }
    }

    private val shellServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            shellService = IS10RootShell.Stub.asInterface(service)
            appendLog("[+] Shizuku shell service connected uid=${safeShizukuUid()}")
            worker.execute { sendPayloadToShell(shellService) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shellService = null
            shellServiceBound = false
            if (flowActive) {
                appendLog("[-] Shizuku shell service disconnected")
                finishRun(1)
            }
        }
    }

    private val shellCallback = object : IS10RootCallback.Stub() {
        override fun onOutput(line: String?) {
            appendLog(line)
            if (line != null && line.startsWith("[*] ")) {
                ui.post { currentStage = line }
            }
            if (line != null && line.startsWith(ROOT_PID_PREFIX)) {
                val pid = line.removePrefix(ROOT_PID_PREFIX).trim()
                if (pid.isNotEmpty()) ui.post { rootPid = pid }
            }
        }

        override fun onExit(code: Int) {
            finishRun(code)
        }
    }

    fun start() {
        if (started) return
        started = true
        shellServiceArgs = Shizuku.UserServiceArgs(ComponentName(context, ShellUserService::class.java))
            .tag("s10root-shell")
            .version(2)
            .processNameSuffix("shell")
            .daemon(false)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        loadPreviousLog()
        openRunLog()
        appendLog("==== S10 Root - Temp Root ====")
        targetMismatch()?.let { appendLog("[-] $it") }
        appendLog("[*] ready (Shizuku bridge + Temp Root)")

        updateShizukuUi()
        checkRootState(false)
        loadGrants()
    }

    fun onResume() {
        if (started) {
            updateShizukuUi()
            loadGrants()
        }
    }

    fun shutdown() {
        if (!started) return
        started = false
        try {
            Shizuku.removeBinderReceivedListener(binderListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
        } catch (_: Throwable) {
        }
        try {
            shellService?.stop()
        } catch (_: Throwable) {
        }
        val args = shellServiceArgs
        if (shellServiceBound && args != null) {
            try {
                Shizuku.unbindUserService(args, shellServiceConnection, true)
            } catch (_: Throwable) {
            }
            shellServiceBound = false
        }
        ui.removeCallbacksAndMessages(null)
        worker.shutdownNow()
        synchronized(logFileLock) {
            try {
                logFileOut?.flush()
                logFileOut?.close()
            } catch (_: IOException) {
            }
            logFileOut = null
        }
    }

    fun refresh() {
        checkRootState(true)
        updateShizukuUi()
        loadGrants()
    }

    fun requestRoot(onConfirm: () -> Unit) {
        if (rootState == RootState.RUNNING || permissionRequestPending) return
        val mismatch = targetMismatch()
        if (mismatch != null) {
            appendLog("[-] $mismatch")
            rootState = RootState.FAILED
            return
        }
        if (isRootActive) {
            appendLog("[*] root is already active")
            checkRootState(true)
            return
        }
        if (!isShizukuReady()) return
        onConfirm()
    }

    fun startRoot() {
        if (rootState == RootState.RUNNING || permissionRequestPending) return
        val mismatch = targetMismatch()
        if (mismatch != null) {
            appendLog("[-] $mismatch")
            rootState = RootState.FAILED
            return
        }
        if (isRootActive) {
            appendLog("[*] root is already active")
            checkRootState(true)
            return
        }
        if (!isShizukuReady()) return
        rootState = RootState.RUNNING
        currentStage = context.getString(R.string.stage_starting)
        keepScreenOn = true
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                beginShellRun()
                return
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                appendLog("[!] Open Shizuku and allow S10 Root shell permission")
                rootState = RootState.IDLE
                keepScreenOn = false
                return
            }
            permissionRequestPending = true
            appendLog("[*] requesting Shizuku shell permission")
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST)
        } catch (t: Throwable) {
            appendLog("[-] Shizuku permission check failed: ${message(t)}")
            flowActive = false
            keepScreenOn = false
            rootState = RootState.FAILED
        }
    }

    private fun beginShellRun() {
        if (flowActive) return
        flowActive = true
        appendLog("==== root flow start ====")
        worker.execute {
            try {
                writeAppPid()
                val dst = File(context.filesDir, PAYLOAD_ASSET)
                stagedPayload = dst
                context.assets.open(PAYLOAD_ASSET).use { input ->
                    FileOutputStream(dst, false).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        out.flush()
                        out.fd.sync()
                    }
                }
                appendLog("[*] payload ready (${dst.length()} bytes)")
                appendLog("[*] binding Shizuku shell user service")
                ui.post { bindShellUserService() }
            } catch (t: Throwable) {
                appendLog("[-] prepare payload failed: ${message(t)}")
                finishRun(1)
            }
        }
    }

    private fun bindShellUserService() {
        if (!flowActive) return
        val args = shellServiceArgs ?: return
        try {
            shellServiceBound = true
            Shizuku.bindUserService(args, shellServiceConnection)
        } catch (t: Throwable) {
            shellServiceBound = false
            appendLog("[-] bind Shizuku shell service failed: ${message(t)}")
            finishRun(1)
        }
    }

    private fun sendPayloadToShell(remote: IS10RootShell?) {
        val payloadFile = stagedPayload ?: return
        if (remote == null || !flowActive) return
        try {
            ParcelFileDescriptor.open(payloadFile, ParcelFileDescriptor.MODE_READ_ONLY).use { payload ->
                remote.run(payload, shellCallback)
            }
            appendLog("[*] payload sent; shell service running")
        } catch (t: Throwable) {
            appendLog("[-] start shell service failed: ${message(t)}")
            finishRun(1)
        }
    }

    private fun finishRun(code: Int) {
        ui.post {
            flowActive = false
            keepScreenOn = false
            appendLog("exit code=$code")
            val args = shellServiceArgs
            if (shellServiceBound && args != null) {
                try {
                    Shizuku.unbindUserService(args, shellServiceConnection, true)
                } catch (_: Throwable) {
                }
                shellServiceBound = false
                shellService = null
            }
            try {
                File(APP_PID_FILE).delete()
            } catch (_: Throwable) {
            }
            if (code == 0) {
                rootActive = true
                rootState = RootState.SUCCESS
            } else {
                rootActive = false
                rootPid = ""
                rootState = RootState.FAILED
            }
            currentStage = ""
            appendLog(if (code == 0) "==== root flow done ====" else "==== root flow failed ====")
            checkRootState(false)
            loadGrants()
        }
    }

    private fun checkRootState(announce: Boolean) {
        worker.execute {
            val result = runSu("id; cat /dev/.s10root/su.pid 2>/dev/null", 15_000)
            val active = result.code == 0 && result.output.startsWith("uid=0")
            val lines = result.output.split(Regex("\\r?\\n"))
            val pid = if (lines.size > 1) lines[1].trim() else ""
            ui.post {
                val keepConfirmed = !active && !flowActive && rootState == RootState.SUCCESS
                if (active) {
                    rootActive = true
                    rootPid = pid
                    if (!flowActive) rootState = RootState.SUCCESS
                } else if (keepConfirmed) {
                    // The root flow finished with code 0. The app process can
                    // start before the su mirror exists, so do not drop a
                    // confirmed session back to Ready on a failed probe.
                    rootActive = true
                    val reason = result.output.trim()
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        ?: "exit ${result.code}"
                    appendLog("[!] root check failed: $reason (restart S10 Root if root shell is unavailable)")
                } else if (!flowActive) {
                    rootActive = false
                    rootPid = ""
                    if (rootState != RootState.FAILED) rootState = RootState.IDLE
                }
                if (announce) {
                    appendLog(if (rootActive) "[+] root is active" else "[-] root is not active")
                }
            }
        }
    }

    private fun writeAppPid() {
        try {
            File(APP_PID_FILE).writeText("${android.os.Process.myPid()}\n")
        } catch (t: Throwable) {
            appendLog("[!] app pid file write failed: ${message(t)}")
        }
    }

    private fun runSu(command: String, timeoutSec: Long): SuResult {
        var process: Process? = null
        try {
            val bin = when {
                File(SU_BIN).canExecute() -> SU_BIN
                File(SU_BIN_FALLBACK).canExecute() -> SU_BIN_FALLBACK
                else -> SU_BIN
            }
            val builder = ProcessBuilder(bin, "-c", command)
            builder.redirectErrorStream(true)
            process = builder.start()
            process.outputStream.close()
            val input = process.inputStream
            val buffer = ByteArrayOutputStream()
            val reader = Thread({
                val buf = ByteArray(4096)
                try {
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        buffer.write(buf, 0, n)
                    }
                } catch (_: IOException) {
                }
            }, "s10root-su-read")
            reader.isDaemon = true
            reader.start()
            val done = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!done) {
                process.destroyForcibly()
                return SuResult(124, "command timed out")
            }
            reader.join(1500)
            return SuResult(process.exitValue(), String(buffer.toByteArray(), StandardCharsets.UTF_8))
        } catch (t: Throwable) {
            return SuResult(127, message(t))
        } finally {
            try {
                process?.destroy()
            } catch (_: Throwable) {
            }
        }
    }

    fun loadGrants() {
        worker.execute {
            val rows = readGrants()
            val display = ArrayList<GrantRow>()
            val pm = context.packageManager
            for (row in rows) {
                val uid: Int
                val until: Long
                val policy: Int
                try {
                    uid = row[0].toInt()
                    policy = row[1].toInt()
                    until = if (row.size > 2) row[2].toLong() else 0L
                } catch (_: Throwable) {
                    continue
                }
                if (until > 0 && until * 1000L <= System.currentTimeMillis()) continue
                var label = "UID $uid"
                var pkg = "uid $uid"
                try {
                    val pkgs = pm.getPackagesForUid(uid)
                    if (pkgs != null && pkgs.isNotEmpty()) {
                        pkg = pkgs[0]
                        val info = pm.getApplicationInfo(pkg, 0)
                        val cs = info.loadLabel(pm)
                        if (cs.isNotEmpty()) label = cs.toString()
                    }
                } catch (_: Throwable) {
                }
                val policyText = context.getString(if (policy == 1) R.string.grant_deny else R.string.grant_allow)
                val expiry = if (until <= 0) {
                    context.getString(R.string.grant_forever)
                } else {
                    context.getString(
                        R.string.grant_until,
                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(until * 1000L)),
                    )
                }
                display.add(GrantRow(uid, label, pkg, "$policyText, $expiry"))
            }
            ui.post { grants = display }
        }
    }

    private fun readGrants(): List<Array<String>> {
        val rows = ArrayList<Array<String>>()
        if (!GRANTS_FILE.isFile) return rows
        try {
            BufferedReader(FileReader(GRANTS_FILE)).use { reader ->
                while (true) {
                    val raw = reader.readLine() ?: break
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val parts = line.split(Regex("\\|"))
                    if (parts.size >= 2) rows.add(parts.toTypedArray())
                }
            }
        } catch (_: Throwable) {
        }
        return rows
    }

    fun revokeGrant(uid: Int) {
        worker.execute {
            var ok = false
            try {
                val keep = ArrayList<String>()
                if (GRANTS_FILE.isFile) {
                    BufferedReader(FileReader(GRANTS_FILE)).use { reader ->
                        while (true) {
                            val raw = reader.readLine() ?: break
                            val t = raw.trim()
                            if (t.isEmpty() || t.startsWith("#")) continue
                            val parts = t.split(Regex("\\|"))
                            if (parts.isNotEmpty() && parts[0] == uid.toString()) continue
                            keep.add(t)
                        }
                    }
                }
                val dir = GRANTS_FILE.parentFile
                if (dir != null) {
                    val tmp = File(dir, "grants.tmp")
                    FileOutputStream(tmp, false).use { out ->
                        out.write("# s10root-su-grants-v1\n".toByteArray(StandardCharsets.UTF_8))
                        for (line in keep) {
                            out.write((line + "\n").toByteArray(StandardCharsets.UTF_8))
                        }
                        out.flush()
                        out.fd.sync()
                    }
                    if (GRANTS_FILE.exists()) GRANTS_FILE.delete()
                    ok = tmp.renameTo(GRANTS_FILE)
                }
            } catch (_: Throwable) {
            }
            val success = ok
            ui.post {
                Toast.makeText(
                    context,
                    if (success) R.string.grant_revoked else R.string.grant_revoke_failed,
                    Toast.LENGTH_SHORT,
                ).show()
                loadGrants()
            }
        }
    }

    fun runTerminal(rawCommand: String): Boolean {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty() || commandRunning) return false
        if (!rootActive) {
            appendTerminal(context.getString(R.string.terminal_not_rooted))
            appendLog("[-] " + context.getString(R.string.terminal_not_rooted))
            checkRootState(false)
            return false
        }
        appendTerminal("$ $cmd")
        commandRunning = true
        worker.execute {
            val result = runSu(cmd, 30)
            ui.post {
                if (result.output.trim().isNotEmpty()) {
                    appendTerminal(result.output.trim())
                }
                appendTerminal("[exit ${result.code}]")
                commandRunning = false
                loadGrants()
            }
        }
        return true
    }

    private fun appendTerminal(text: String) {
        terminalOutput = if (terminalOutput.isEmpty()) text else "$terminalOutput\n$text"
    }

    fun requestReboot(onConfirm: () -> Unit) {
        if (!rebootInFlight) onConfirm()
    }

    fun doReboot() {
        if (rebootInFlight) return
        rebootInFlight = true
        appendLog("[*] rebooting phone; root will be gone after restart")
        worker.execute {
            val result = runSu(REBOOT_COMMAND, 5)
            ui.post {
                rebootInFlight = false
                if (result.code == 0) {
                    appendLog("[*] reboot requested")
                } else {
                    val reason = result.output.trim()
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        ?: "exit ${result.code}"
                    appendLog("[-] reboot failed: $reason")
                    Toast.makeText(context, R.string.reboot_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun copyLogs() {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = synchronized(logBuffer) { logBuffer.toString() }
            cm.setPrimaryClip(ClipData.newPlainText("s10root-log", text))
            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(context, R.string.copy_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun copyDeviceDetails() {
        val verified = targetVerified()
        val targetText = context.getString(
            when (verified) {
                true -> R.string.target_supported
                false -> R.string.target_unsupported
                null -> R.string.target_unknown
            },
        )
        val details = context.getString(R.string.details_model_label) + ": " + Build.MODEL + "\n" +
            context.getString(R.string.summary_android_label) + ": " + Build.VERSION.RELEASE + "\n" +
            context.getString(R.string.details_build_label) + ": " + displayBuild + "\n" +
            context.getString(R.string.details_kernel_label) + ": " + kernelRelease + "\n" +
            context.getString(R.string.details_target_label) + ": " + targetText
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("s10-device-details", details))
            Toast.makeText(context, R.string.details_copied, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(context, R.string.details_copy_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun openShizuku() {
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            if (intent == null) {
                Toast.makeText(context, R.string.shizuku_open_failed, Toast.LENGTH_SHORT).show()
                return
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Throwable) {
            Toast.makeText(context, R.string.shizuku_open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun targetVerified(): Boolean? {
        val display = Build.DISPLAY
        val target = SUPPORTED_TARGETS.firstOrNull {
            it.model == Build.MODEL && display != null && display.contains(it.build)
        } ?: return false
        val kernel = kernelRelease
        if (kernel == "unknown") return null
        return target.kernel == kernel
    }

    fun targetMismatch(): String? {
        val modelTargets = SUPPORTED_TARGETS.filter { it.model == Build.MODEL }
        if (modelTargets.isEmpty()) return "Unsupported model: ${Build.MODEL}"
        val display = Build.DISPLAY
        val target = modelTargets.firstOrNull { display != null && display.contains(it.build) }
            ?: return "Unsupported build: $display"
        val kernel = kernelRelease
        if (kernel != "unknown" && kernel != target.kernel) return "Unsupported kernel: $kernel"
        return null
    }

    private fun readKernelRelease(): String {
        try {
            BufferedReader(FileReader("/proc/version")).use { reader ->
                val line = reader.readLine()
                if (line != null) {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 3) return parts[2]
                }
            }
        } catch (_: Throwable) {
        }
        try {
            val process = ProcessBuilder("uname", "-r").redirectErrorStream(true).start()
            BufferedReader(process.inputStream.reader()).use { reader ->
                val line = reader.readLine()
                if (!line.isNullOrBlank()) return line.trim()
            }
        } catch (_: Throwable) {
        }
        return "unknown"
    }

    private fun updateShizukuUi() {
        try {
            if (!Shizuku.pingBinder()) {
                shizukuConnected = false
                shizukuUid = -1
                return
            }
            shizukuConnected = true
            shizukuUid = Shizuku.getUid()
        } catch (_: Throwable) {
            shizukuConnected = false
            shizukuUid = -1
        }
    }

    private fun isShizukuReady(): Boolean {
        try {
            if (!Shizuku.pingBinder()) {
                appendLog("[!] Shizuku is not running; start it with Wireless debugging first")
                updateShizukuUi()
                return false
            }
            if (Shizuku.isPreV11()) {
                appendLog("[-] Shizuku API is too old for the shell user service")
                return false
            }
            return true
        } catch (t: Throwable) {
            appendLog("[-] Shizuku unavailable: ${message(t)}")
            return false
        }
    }

    private fun safeShizukuUid(): Int {
        return try {
            Shizuku.getUid()
        } catch (_: Throwable) {
            -1
        }
    }

    private fun loadPreviousLog() {
        val file = File(context.filesDir, RUN_LOG_NAME)
        if (!file.isFile) return
        try {
            BufferedReader(FileReader(file)).use { reader ->
                var count = 0
                val previous = StringBuilder()
                while (count < 300) {
                    val line = reader.readLine() ?: break
                    previous.append(line).append('\n')
                    count++
                }
                if (previous.isNotEmpty()) {
                    synchronized(logBuffer) { logBuffer.append(previous) }
                    val lines = previous.toString().split(Regex("\\r?\\n")).dropLastWhile { it.isEmpty() }
                    lines.forEach { logLines.add(it) }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun openRunLog() {
        logFileOut = try {
            FileOutputStream(File(context.filesDir, RUN_LOG_NAME), false)
        } catch (_: Throwable) {
            null
        }
    }

    private fun appendLog(line: String?) {
        val msg = line ?: ""
        synchronized(logBuffer) {
            logBuffer.append(msg).append('\n')
        }
        synchronized(logFileLock) {
            val out = logFileOut
            if (out != null) {
                try {
                    out.write((msg + "\n").toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                } catch (_: Throwable) {
                }
            }
        }
        ui.post {
            if (logLines.size >= MAX_LOG_LINES) {
                logLines.removeAt(0)
            }
            logLines.add(msg)
        }
    }

    private data class SuResult(val code: Int, val output: String)

    private fun message(t: Throwable?): String {
        if (t == null) return "unknown error"
        val msg = t.message
        return if (msg.isNullOrBlank()) t.javaClass.simpleName else msg.trim()
    }
}
