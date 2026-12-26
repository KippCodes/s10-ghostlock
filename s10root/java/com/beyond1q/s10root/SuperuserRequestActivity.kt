package com.beyond1q.s10root

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.regex.Pattern

/**
 * Superuser request dialog for the built-in root daemon. It writes the
 * decision straight to /sdcard/.s10root-su/resp/<nonce>; the root daemon
 * records the persistent grant and starts or denies the command.
 */
class SuperuserRequestActivity : ComponentActivity() {
    companion object {
        private val NONCE_PATTERN = Pattern.compile("[0-9a-f]{16,64}")
        private val PACKAGE_PATTERN = Pattern.compile("[A-Za-z0-9._]+")
        private val DURATION_SECONDS = longArrayOf(
            0, 600, 1200, 1800, 3600, 7200, 14400, 28800, 43200, 86400,
        )
        private const val REQUEST_TIMEOUT_MS = 85_000L
        private val STORE_DIR = File("/sdcard/.s10root-su")
    }

    private val ui = Handler(Looper.getMainLooper())

    private var nonce: String? = null
    private var uid: Int = -1
    private var packageName: String = ""
    private var decided: Boolean = false

    private var appLabel by mutableStateOf("")
    private var appIcon by mutableStateOf<ImageBitmap?>(null)
    private var durationIndex by mutableStateOf(0)
    private var choosingDuration by mutableStateOf(false)

    private val timeout = Runnable {
        if (!decided) decide("DENY")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val intent: Intent? = intent
        val n = intent?.getStringExtra("nonce")
        val u = intent?.getIntExtra("uid", -1) ?: -1
        val p = intent?.getStringExtra("pkg")
        if (n == null || !NONCE_PATTERN.matcher(n).matches() || u < 0) {
            finishAndRemoveTask()
            return
        }
        nonce = n
        uid = u
        packageName = p ?: ""

        val pm = packageManager
        var label: String? = null
        var drawable: Drawable? = null
        if (PACKAGE_PATTERN.matcher(packageName).matches()) {
            try {
                val info = pm.getApplicationInfo(packageName, 0)
                if (info.uid == uid) {
                    label = info.loadLabel(pm).toString()
                    drawable = info.loadIcon(pm)
                }
            } catch (_: PackageManager.NameNotFoundException) {
            }
        }
        if (label.isNullOrBlank()) {
            try {
                val pkgs = pm.getPackagesForUid(uid)
                val match = pkgs?.firstOrNull { p ->
                    try {
                        pm.getApplicationInfo(p, 0).uid == uid
                    } catch (_: PackageManager.NameNotFoundException) {
                        false
                    }
                }
                if (match != null) {
                    val info = pm.getApplicationInfo(match, 0)
                    packageName = match
                    label = info.loadLabel(pm).toString()
                    drawable = info.loadIcon(pm)
                }
            } catch (_: Throwable) {
            }
        }
        if (label.isNullOrBlank()) {
            label = "UID $uid"
            drawable = pm.defaultActivityIcon
        }
        appLabel = label
        appIcon = drawable?.toImageBitmap((48 * resources.displayMetrics.density).toInt().coerceAtLeast(96))

        setContent {
            S10RootTheme {
                SuperuserPrompt()
            }
        }

        ui.postDelayed(timeout, REQUEST_TIMEOUT_MS)
    }

    @androidx.compose.runtime.Composable
    private fun SuperuserPrompt() {
        val durationOptions = stringArrayResource(R.array.superuser_duration_options).toList()
        val dark = isSystemInDarkTheme()
        WindowDialog(
            show = true,
            title = if (choosingDuration) {
                stringResource(R.string.superuser_duration_label)
            } else {
                stringResource(R.string.superuser_request_title)
            },
            summary = if (choosingDuration) null else stringResource(R.string.superuser_request_message),
            largeScreen = true,
            onDismissRequest = {
                if (choosingDuration) {
                    choosingDuration = false
                } else {
                    decide("DENY")
                }
            },
            content = {
                if (choosingDuration) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        durationOptions.chunked(2).forEachIndexed { rowIndex, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEachIndexed { col, option ->
                                    val index = rowIndex * 2 + col
                                    TextButton(
                                        text = option,
                                        onClick = {
                                            durationIndex = index
                                            choosingDuration = false
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = if (index == durationIndex) {
                                            ButtonDefaults.textButtonColorsPrimary()
                                        } else {
                                            ButtonDefaults.textButtonColors()
                                        },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { choosingDuration = false },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            appIcon?.let { icon ->
                                Icon(
                                    bitmap = icon,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    tint = Color.Unspecified,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = appLabel,
                                    style = MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (packageName.startsWith("uid:")) "uid $uid" else packageName,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Card(
                            onClick = { choosingDuration = true },
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            colors = CardDefaults.defaultColors(
                                color = MiuixTheme.colorScheme.secondaryContainer,
                                contentColor = MiuixTheme.colorScheme.onSecondaryContainer,
                            ),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.superuser_duration_label),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
                                    )
                                    Text(
                                        text = durationOptions.getOrElse(durationIndex) { durationOptions.first() },
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                Icon(
                                    imageVector = MiuixIcons.ChevronForward,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TextButton(
                                text = stringResource(R.string.superuser_deny),
                                onClick = { decide("DENY") },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = stringResource(R.string.superuser_grant),
                                onClick = {
                                    val seconds = DURATION_SECONDS.getOrElse(durationIndex) { 0L }
                                    decide("ALLOW $seconds")
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            },
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!decided) {
            decide("DENY")
        } else {
            finishAndRemoveTask()
        }
    }

    private fun decide(response: String) {
        if (decided) return
        decided = true
        ui.removeCallbacks(timeout)
        val ok = writeResponse(response)
        if (!ok) {
            Toast.makeText(this, R.string.superuser_request_failed, Toast.LENGTH_SHORT).show()
        }
        // The prompt runs in its own task over the requesting app. Removing
        // the task returns the user to that app instead of S10 Root.
        finishAndRemoveTask()
    }

    private fun writeResponse(response: String): Boolean {
        return try {
            val respDir = File(STORE_DIR, "resp")
            if (!respDir.isDirectory && !respDir.mkdirs()) return false
            val nonceValue = nonce ?: return false
            val tmp = File(respDir, ".$nonceValue.tmp")
            FileOutputStream(tmp, false).use { out ->
                out.write((response + "\n").toByteArray(StandardCharsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            val dst = File(respDir, nonceValue)
            if (dst.exists()) dst.delete()
            tmp.renameTo(dst)
        } catch (_: Throwable) {
            false
        }
    }

    override fun onDestroy() {
        ui.removeCallbacks(timeout)
        super.onDestroy()
    }
}

private fun Drawable.toImageBitmap(sizePx: Int): ImageBitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val oldBounds = bounds
    setBounds(0, 0, sizePx, sizePx)
    draw(canvas)
    bounds = oldBounds
    return bitmap.asImageBitmap()
}
