package com.beyond1q.s10root;

import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.system.ErrnoException;
import android.system.Os;
import android.system.StructUtsname;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Shizuku user service. Shizuku starts this class as UID 2000 when its
 * backend is Wireless debugging / ADB, so the exploit and /sdcard staging run
 * through the same shell route as root_s10.sh.
 */
public final class ShellUserService extends IS10RootShell.Stub {
    private static final String STAGE_DIR = "/data/local/tmp/.s10root-app";
    private static final String TMP_DIR = "/data/local/tmp";
    private static final String SDCARD = "/sdcard";
    private static final String ROOTD_STAGE_DIR = SDCARD + "/.s10root-rootd";

    static final String MSG_SHIZUKU_HANDOFF = "[*] handing off to root Shizuku";

    private static final String[][] SUPPORTED_TARGETS = {
            {"SM-G973U1", "G973U1UEU9IXE1", "4.14.190-25741239-abG973U1UEU9IXE1"},
            {"SM-G973U1", "G973U1UEU9IXJ1", "4.14.190-25741239-abG973U1UEU9IXJ1"},
            {"SM-G973U", "G973USQU9IXE2", "4.14.190-25741239-abG973USQU9IXE2"},
            {"SM-G970U", "G970USQU9IXE2", "4.14.190-25741239-abG970USQU9IXE2"},
    };

    private static final String PAYLOAD_MANIFEST = "manifest.txt";
    private static final List<String> REQUIRED_PAYLOAD = Collections.unmodifiableList(Arrays.asList(
            "s10phys",
            "s10su",
            "s10binmgr",
            "s10exec.so",
            "rootd_setup.sh"
    ));
    private static final Set<String> EXECUTABLE_PAYLOAD = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "s10phys", "s10su", "s10binmgr"
    )));
    private static final List<String> ROOTD_PAYLOAD = Collections.unmodifiableList(Arrays.asList(
            "s10su", "s10binmgr", "s10exec.so", "rootd_setup.sh"
    ));

    private final Object processLock = new Object();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile Process activeProcess;

    public ShellUserService() {
    }

    @Override
    public void run(ParcelFileDescriptor payload, IS10RootCallback callback) throws RemoteException {
        if (Os.getuid() == 0) {
            closeQuietly(payload);
            verify(callback);
            return;
        }
        if (payload == null) {
            sendOutput(callback, "[-] missing payload");
            sendExit(callback, 1);
            return;
        }
        synchronized (processLock) {
            if (!running.compareAndSet(false, true)) {
                closeQuietly(payload);
                sendOutput(callback, "[-] root flow is already running");
                sendExit(callback, 1);
                return;
            }
            cancelled.set(false);
            try {
                String existing = runShellCapture("/system_ext/bin/su -c id 2>&1", 15).trim();
                if (existing.startsWith("uid=0")) {
                    running.set(false);
                    closeQuietly(payload);
                    sendOutput(callback, "[+] root is already active");
                    sendOutput(callback, "[+] reboot the phone to drop root; nothing was flashed");
                    sendExit(callback, 0);
                    return;
                }
            } catch (Throwable t) {
                running.set(false);
                closeQuietly(payload);
                sendOutput(callback, "[-] root check failed: " + message(t));
                sendExit(callback, 1);
                return;
            }
            try {
                stagePayload(payload);
            } catch (Throwable t) {
                running.set(false);
                closeQuietly(payload);
                sendOutput(callback, "[-] stage payload failed: " + message(t));
                sendExit(callback, 1);
                return;
            }
        }
        Thread worker = new Thread(() -> {
            try {
                execute(callback);
            } finally {
                running.set(false);
            }
        }, "s10root-shell");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public void verify(final IS10RootCallback callback) throws RemoteException {
        Thread worker = new Thread(() -> {
            int exitCode = 1;
            try {
                int uid = Os.getuid();
                sendOutput(callback, "[*] verification service uid=" + uid);
                if (uid != 0) {
                    throw new IOException("Shizuku is not running as root (uid " + uid + ")");
                }
                verifyRootState(callback);
                exitCode = 0;
            } catch (Throwable t) {
                sendOutput(callback, "[-] " + message(t));
            } finally {
                sendExit(callback, exitCode);
            }
        }, "s10root-verify");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public void stop() {
        cancelled.set(true);
        Process current = activeProcess;
        if (current != null) {
            current.destroy();
        }
    }

    // Shizuku sends transaction 16777115 (16777114 in AIDL) on unbind with
    // remove=true; the service must exit itself or the process leaks.
    @Override
    public void destroy() {
        cancelled.set(true);
        Process current = activeProcess;
        if (current != null) {
            current.destroy();
        }
        System.exit(0);
    }

    private void execute(IS10RootCallback callback) {
        int exitCode = 1;
        try {
            checkTarget(callback);
            int uid = Os.getuid();
            sendOutput(callback, "[*] shell service uid=" + uid);
            if (uid != 2000) {
                throw new IOException("shell service must run as uid 2000 (Shizuku via Wireless debugging), got uid "
                        + uid + "; reboot and start Shizuku in shell mode");
            }

            sendOutput(callback, "[*] clearing stale s10phys and markers");
            runShellCapture("/system/bin/pkill -x s10phys 2>/dev/null; true", 10);
            sleepChecked(500);
            clearMarkers();
            sendOutput(callback, "[*] preparing built-in root manager store");
            runShellCapture("/system/bin/mkdir -p /sdcard/.s10root-su/req /sdcard/.s10root-su/resp"
                    + " && /system/bin/chmod 777 /sdcard/.s10root-su /sdcard/.s10root-su/req /sdcard/.s10root-su/resp"
                    + " && { [ -f /sdcard/.s10root-su/grants.db ] || : > /sdcard/.s10root-su/grants.db; }"
                    + " && /system/bin/chmod 666 /sdcard/.s10root-su/grants.db", 15);

            sendOutput(callback, "[*] preparing fscrypt keyring courier");
            String courierOut = runShellCapture("/data/local/tmp/.s10root-app/s10su --mkcourier"
                    + " /data/local/tmp/.s10root-app/fskey 2>&1", 15).trim();
            if (courierOut.matches("[0-9]+")) {
                sendOutput(callback, "[*] keyring courier: " + firstLine(courierOut));
            } else {
                sendOutput(callback, "[!] keyring courier unavailable: " + firstLine(courierOut));
            }

            File stage = new File(STAGE_DIR);
            copyFile(new File(stage, "s10phys"), new File(TMP_DIR, "s10phys"), 0755);

            sendOutput(callback, "[*] launching exploit - the phone will lag for a few seconds, do not touch it");
            runShellCapture("cd /data/local/tmp; /system/bin/nohup ./s10phys phy 0 sx </dev/null >/dev/null 2>&1 &", 15);
            sleepChecked(2000);
            if (!isProcessRunning("s10phys")) {
                dumpPhyLog(callback);
                throw new IOException("s10phys exited immediately; nothing was changed");
            }

            sendOutput(callback, "[*] waiting for the root helper (up to 180 s)");
            if (!waitForRootHelper(180)) {
                dumpPhyLog(callback);
                throw new IOException("root helper did not come up; reboot the phone and retry");
            }
            sendOutput(callback, "[+] root helper is up");

            sendOutput(callback, "[*] starting built-in root daemon (no Magisk)");
            try {
                stageRootdFiles(stage);
                runStage(callback, "sh " + ROOTD_STAGE_DIR + "/rootd_setup.sh", "rootd_setup_done", 180);
            } finally {
                try {
                    deleteRecursively(new File(ROOTD_STAGE_DIR));
                } catch (IOException e) {
                    sendOutput(callback, "[!] cleanup root setup stage failed: " + message(e));
                }
            }

            String idout = "";
            for (int i = 0; i < 10; i++) {
                idout = runShellCapture("/system_ext/bin/su -c id 2>&1", 30).trim();
                if (idout.startsWith("uid=0")) {
                    break;
                }
                sleepChecked(1000);
            }
            if (!idout.startsWith("uid=0")) {
                dumpPhyLog(callback);
                throw new IOException("su -c id returned '" + (idout.isEmpty() ? "nothing" : firstLine(idout)) + "'");
            }
            sendOutput(callback, "[+] su -c id : " + firstLine(idout));

            sendOutput(callback, "[*] verifying built-in root manager");
            String pidOut = firstLine(runShellCapture("/system_ext/bin/su -c 'cat /dev/.s10root/su.pid' 2>/dev/null", 15));
            if (pidOut.isEmpty()) {
                throw new IOException("root daemon pid file is missing");
            }
            sendOutput(callback, "[+] root daemon pid: " + pidOut);
            String enforce = firstLine(runShellCapture("/system/bin/getenforce 2>/dev/null", 10));
            if (!enforce.isEmpty()) {
                sendOutput(callback, "[*] SELinux: " + enforce);
            }
            String locked = firstLine(runShellCapture("/system/bin/getprop ro.boot.flash.locked 2>/dev/null", 10));
            if (!locked.isEmpty()) {
                sendOutput(callback, "[*] bootloader locked: " + locked);
            }
            sendOutput(callback, "[+] Temp Root is live");
            sendOutput(callback, "[+] reboot drops root; nothing was flashed");
            exitCode = 0;
        } catch (Throwable t) {
            if (cancelled.get()) {
                sendOutput(callback, "[-] stopped");
            } else {
                sendOutput(callback, "[-] " + message(t));
            }
        } finally {
            activeProcess = null;
            sendExit(callback, exitCode);
        }
    }

    private void checkTarget(IS10RootCallback callback) throws IOException, InterruptedException {
        String model = runShellCapture("/system/bin/getprop ro.product.model", 10).trim();
        String display = runShellCapture("/system/bin/getprop ro.build.display.id", 10).trim();
        StructUtsname uts = Os.uname();
        String kernel = uts.release.trim();
        sendOutput(callback, "[*] target " + model + " / " + display);
        sendOutput(callback, "[*] kernel " + kernel);
        String expectedKernel = null;
        for (String[] target : SUPPORTED_TARGETS) {
            if (target[0].equals(model) && display.contains(target[1])) {
                expectedKernel = target[2];
                break;
            }
        }
        if (expectedKernel == null) {
            boolean modelKnown = false;
            for (String[] target : SUPPORTED_TARGETS) {
                if (target[0].equals(model)) { modelKnown = true; break; }
            }
            if (!modelKnown) {
                throw new IOException("unsupported model '" + model + "' (expected SM-G973U1, SM-G973U, or SM-G970U)");
            }
            throw new IOException("unsupported build '" + display + "' (expected G973U1UEU9IXE1, G973U1UEU9IXJ1, G973USQU9IXE2, or G970USQU9IXE2)");
        }
        if (!expectedKernel.equals(kernel)) {
            throw new IOException("unsupported kernel '" + kernel + "' (expected " + expectedKernel + ")");
        }
    }

    // ---------------------------------------------------------------- staging

    private static void stagePayload(ParcelFileDescriptor payload) throws IOException {
        File stage = new File(STAGE_DIR);
        deleteRecursively(stage);
        if (!stage.mkdirs()) {
            throw new IOException("cannot create " + STAGE_DIR);
        }
        Set<String> extracted = new LinkedHashSet<>();
        try (ParcelFileDescriptor.AutoCloseInputStream in =
                     new ParcelFileDescriptor.AutoCloseInputStream(payload);
             ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory()) {
                    continue;
                }
                validateEntryName(name);
                if (!extracted.add(name)) {
                    throw new IOException("duplicate payload entry: " + name);
                }
                File dest = new File(stage, name);
                ensureInside(stage, dest);
                File parent = dest.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IOException("cannot create " + parent);
                }
                try (FileOutputStream out = new FileOutputStream(dest, false)) {
                    copy(zip, out);
                    out.getFD().sync();
                }
                zip.closeEntry();
                chmod(dest, EXECUTABLE_PAYLOAD.contains(name) ? 0755 : 0644);
            }
        }
        verifyManifest(stage, extracted);
    }

    private static void verifyManifest(File stage, Set<String> extracted) throws IOException {
        File manifest = new File(stage, PAYLOAD_MANIFEST);
        if (!manifest.isFile()) {
            throw new IOException("missing " + PAYLOAD_MANIFEST);
        }
        Map<String, String[]> entries = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(manifest), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                String[] parts = line.split("\\s+", 3);
                if (parts.length != 3) {
                    throw new IOException("bad manifest line: " + line);
                }
                String hash = parts[0];
                String name = parts[2];
                validateEntryName(name);
                if (!hash.matches("[0-9a-f]{64}")) {
                    throw new IOException("bad manifest hash for " + name);
                }
                long size;
                try {
                    size = Long.parseLong(parts[1]);
                } catch (NumberFormatException e) {
                    throw new IOException("bad manifest size for " + name, e);
                }
                if (size < 0) {
                    throw new IOException("bad manifest size for " + name);
                }
                if (entries.put(name, new String[]{hash, Long.toString(size)}) != null) {
                    throw new IOException("duplicate manifest entry: " + name);
                }
            }
        }
        Set<String> required = new HashSet<>(REQUIRED_PAYLOAD);
        if (!entries.keySet().equals(required)) {
            throw new IOException("payload manifest does not match the required file set");
        }
        Set<String> expectedExtracted = new HashSet<>(required);
        expectedExtracted.add(PAYLOAD_MANIFEST);
        if (!extracted.equals(expectedExtracted)) {
            throw new IOException("payload archive does not match the manifest");
        }
        for (Map.Entry<String, String[]> e : entries.entrySet()) {
            File file = new File(stage, e.getKey());
            if (!file.isFile()) {
                throw new IOException("missing payload file: " + e.getKey());
            }
            long wantSize = Long.parseLong(e.getValue()[1]);
            if (file.length() != wantSize) {
                throw new IOException("size mismatch for " + e.getKey());
            }
            if (!e.getValue()[0].equals(sha256(file))) {
                throw new IOException("hash mismatch for " + e.getKey());
            }
        }
    }

    private static void validateEntryName(String name) throws IOException {
        if (name == null || name.isEmpty() || name.startsWith("/") || name.contains("\\")
                || name.indexOf('\0') >= 0) {
            throw new IOException("unsafe payload entry: " + name);
        }
        for (String part : name.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new IOException("unsafe payload entry: " + name);
            }
        }
    }

    private static void ensureInside(File stage, File dest) throws IOException {
        String base = stage.getCanonicalPath();
        String path = dest.getCanonicalPath();
        if (!path.startsWith(base + File.separator)) {
            throw new IOException("payload entry escapes stage dir: " + dest);
        }
    }

    private static String sha256(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }
        StringBuilder sb = new StringBuilder(64);
        for (byte b : digest.digest()) {
            sb.append(Character.forDigit((b >>> 4) & 0xf, 16));
            sb.append(Character.forDigit(b & 0xf, 16));
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- root helper stages

    private void clearMarkers() throws IOException {
        String[] paths = {
                "/sdcard/go", "/sdcard/root_ok", "/sdcard/cmd.sh", "/sdcard/cmd.sh.tmp",
                "/sdcard/cmd.run", "/sdcard/cmd.out", "/sdcard/cmd.done",
                "/data/local/tmp/phy.log"
        };
        for (String path : paths) {
            File file = new File(path);
            if (file.exists() && !file.delete()) {
                throw new IOException("cannot remove " + path);
            }
        }
    }

    private boolean isProcessRunning(String name) throws IOException, InterruptedException {
        return !runShellCapture("/system/bin/pidof " + name + " 2>/dev/null", 10).trim().isEmpty();
    }

    private void verifyRootState(IS10RootCallback callback) throws IOException, InterruptedException {
        String rootOk = readTextIfExists(new File(SDCARD, "root_ok"));
        if (rootOk == null || !rootOk.contains("READY")) {
            throw new IOException("root helper marker is not READY; reboot and rerun the root flow");
        }
        File done = new File(SDCARD, "cmd.done");
        File out = new File(SDCARD, "cmd.out");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        String stageOut = null;
        while (System.nanoTime() < deadline) {
            if (cancelled.get()) {
                throw new IOException("cancelled");
            }
            stageOut = readTextIfExists(out);
            if (stageOut != null && done.isFile()) {
                break;
            }
            sleepChecked(500);
        }
        if (stageOut == null || !done.isFile()) {
            throw new IOException("Shizuku root setup did not finish in /sdcard/cmd.out");
        }
        if (!stageOut.contains("shizuku_root_done")) {
            String srvNow = firstLine(runShellCapture("/system/bin/pidof shizuku_server 2>/dev/null", 10));
            if (srvNow.isEmpty()) {
                throw new IOException("Shizuku root setup did not complete");
            }
            sendOutput(callback, "[!] setup script check raced; root Shizuku server is running (pid " + srvNow + ")");
        }
        File suWrapper = new File("/system_ext/bin/su");
        if (!suWrapper.isFile() || !suWrapper.canExecute()) {
            throw new IOException("su wrapper is missing at " + suWrapper);
        }
        // Do not exec su here: DEFEX kills su launched by a uid-0 task.
        // The shell stage already verified su -c id before the handoff; this
        // verifier proves the new Shizuku server itself is root.
        String idout = firstLine(runShellCapture("/system/bin/id 2>&1", 10));
        if (!idout.startsWith("uid=0")) {
            throw new IOException("verifier is not root: " + (idout.isEmpty() ? "no output" : idout));
        }
        sendOutput(callback, "[+] verifier id : " + idout);
        String enforce = firstLine(runShellCapture("/system/bin/getenforce 2>/dev/null", 10));
        if (!enforce.isEmpty()) {
            sendOutput(callback, "[*] SELinux: " + enforce);
        }
        String locked = firstLine(runShellCapture("/system/bin/getprop ro.boot.flash.locked 2>/dev/null", 10));
        if (!locked.isEmpty()) {
            sendOutput(callback, "[*] bootloader locked: " + locked);
        }
        String srv = firstLine(runShellCapture("/system/bin/pidof shizuku_server 2>/dev/null", 10));
        if (srv.isEmpty()) {
            dumpPhyLog(callback);
            throw new IOException("Shizuku root server is not running after setup");
        }
        sendOutput(callback, "[+] Shizuku root server pid: " + srv);
        runShellCapture("/system/bin/am force-stop moe.shizuku.privileged.api", 15);
        sendOutput(callback, "[+] Temp Root is live");
        sendOutput(callback, "[+] reboot the phone to drop root; nothing was flashed");
    }

    private boolean waitForRootHelper(long seconds) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            if (cancelled.get()) {
                throw new IOException("cancelled");
            }
            String content = readTextIfExists(new File(SDCARD, "root_ok"));
            if (content != null && content.contains("READY")) {
                return true;
            }
            sleepChecked(1000);
        }
        return false;
    }

    private void runStage(IS10RootCallback callback, String command, String expected, long timeoutSec)
            throws IOException, InterruptedException {
        File out = new File(SDCARD, "cmd.out");
        File done = new File(SDCARD, "cmd.done");
        File script = new File(SDCARD, "cmd.sh");
        File tmp = new File(SDCARD, "cmd.sh.tmp");
        File run = new File(SDCARD, "cmd.run");
        for (File file : new File[]{out, done, script, tmp, run}) {
            if (file.exists() && !file.delete()) {
                throw new IOException("cannot remove " + file);
            }
        }
        try (FileOutputStream fos = new FileOutputStream(tmp, false)) {
            fos.write((command + "\n").getBytes(StandardCharsets.UTF_8));
            fos.getFD().sync();
        }
        if (!tmp.renameTo(script)) {
            throw new IOException("cannot publish /sdcard/cmd.sh");
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSec);
        while (!done.exists()) {
            if (cancelled.get()) {
                throw new IOException("cancelled");
            }
            if (System.nanoTime() > deadline) {
                throw new IOException("timed out: " + command);
            }
            Thread.sleep(500);
        }
        String output = readTextIfExists(out);
        if (output == null) {
            output = "";
        }
        if (!output.isEmpty()) {
            for (String line : output.split("\r?\n")) {
                if (!line.isEmpty()) {
                    sendOutput(callback, line);
                }
            }
        }
        if (!output.contains(expected)) {
            throw new IOException("stage '" + command + "' did not report " + expected);
        }
    }

    private void dumpPhyLog(IS10RootCallback callback) {
        sendOutput(callback, "--- /data/local/tmp/phy.log (tail) ---");
        try {
            String text = readTextIfExists(new File(TMP_DIR, "phy.log"));
            if (text == null) {
                sendOutput(callback, "(no phy.log)");
            } else {
                List<String> lines = new ArrayList<>();
                for (String line : text.split("\r?\n")) {
                    if (!line.isEmpty()) {
                        lines.add(line);
                    }
                }
                int start = Math.max(0, lines.size() - 40);
                for (int i = start; i < lines.size(); i++) {
                    sendOutput(callback, lines.get(i));
                }
            }
        } catch (IOException e) {
            sendOutput(callback, "cannot read phy.log: " + message(e));
        }
        sendOutput(callback, "--- end log ---");
    }

    // ---------------------------------------------------------------- file helpers

    private static void stageRootdFiles(File stage) throws IOException {
        File rootStage = new File(ROOTD_STAGE_DIR);
        deleteRecursively(rootStage);
        if (!rootStage.mkdirs()) {
            throw new IOException("cannot create " + ROOTD_STAGE_DIR);
        }
        for (String name : ROOTD_PAYLOAD) {
            copyToSdcard(new File(stage, name), new File(rootStage, name));
        }
        File fskey = new File(stage, "fskey");
        if (fskey.isFile()) {
            copyToSdcard(fskey, new File(rootStage, "fskey"));
        }
    }

    private static void copyToSdcard(File src, File dst) throws IOException {
        copyFile(src, dst, -1);
    }

    private static void copyFile(File src, File dst, int mode) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("cannot create " + parent);
        }
        File tmp = new File(parent, "." + dst.getName() + ".tmp");
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(tmp, false)) {
            copy(in, out);
            out.getFD().sync();
        }
        if (mode >= 0) {
            chmod(tmp, mode);
        }
        if (dst.exists() && !dst.delete()) {
            tmp.delete();
            throw new IOException("cannot replace " + dst);
        }
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            throw new IOException("cannot rename " + tmp + " to " + dst);
        }
        if (mode >= 0) {
            chmod(dst, mode);
        }
    }

    private static void chmod(File file, int mode) throws IOException {
        try {
            Os.chmod(file.getAbsolutePath(), mode);
        } catch (ErrnoException e) {
            throw new IOException("chmod failed for " + file, e);
        }
    }

    private String runShellCapture(String command, long timeoutSec) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder("/system/bin/sh", "-c", command);
        builder.redirectErrorStream(true);
        Process process = builder.start();
        activeProcess = process;
        try {
            process.getOutputStream().close();
            final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> {
                try (InputStream in = process.getInputStream()) {
                    copy(in, buffer);
                } catch (IOException ignored) {
                }
            }, "s10root-capture");
            reader.setDaemon(true);
            reader.start();
            boolean finished = process.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("command timed out: " + command);
            }
            reader.join(2000);
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (activeProcess == process) {
                activeProcess = null;
            }
        }
    }

    private void sleepChecked(long millis) throws IOException, InterruptedException {
        long deadline = System.currentTimeMillis() + millis;
        while (true) {
            if (cancelled.get()) {
                throw new IOException("cancelled");
            }
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) {
                return;
            }
            Thread.sleep(Math.min(remaining, 250));
        }
    }

    private static String readTextIfExists(File file) throws IOException {
        if (!file.isFile()) {
            return null;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void deleteRecursively(File file) throws IOException {
        if (!file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete()) {
            throw new IOException("cannot delete " + file);
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        int count;
        while ((count = in.read(buffer)) != -1) {
            out.write(buffer, 0, count);
        }
        out.flush();
    }

    private static String firstLine(String text) {
        int idx = text.indexOf('\n');
        String line = idx >= 0 ? text.substring(0, idx) : text;
        return line.trim();
    }

    private static void sendOutput(IS10RootCallback callback, String line) {
        if (callback == null) {
            return;
        }
        try {
            callback.onOutput(line);
        } catch (RemoteException ignored) {
        }
    }

    private static void sendExit(IS10RootCallback callback, int code) {
        if (callback == null) {
            return;
        }
        try {
            callback.onExit(code);
        } catch (RemoteException ignored) {
        }
    }

    private static void closeQuietly(ParcelFileDescriptor fd) {
        if (fd == null) {
            return;
        }
        try {
            fd.close();
        } catch (IOException ignored) {
        }
    }

    private static String message(Throwable t) {
        String message = t.getMessage();
        return message == null ? t.getClass().getSimpleName() : message;
    }
}
