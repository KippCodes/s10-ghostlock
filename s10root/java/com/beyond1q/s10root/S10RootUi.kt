package com.beyond1q.s10root

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.ExpandLess
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Notes
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun S10RootTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val controller = remember(dark) {
        ThemeController(colorSchemeMode = ColorSchemeMode.MonetSystem, isDark = dark)
    }
    MiuixTheme(controller = controller, content = content)
}

private enum class S10Tab(val labelRes: Int, val icon: ImageVector) {
    Home(R.string.nav_home, MiuixIcons.Home),
    Root(R.string.nav_root, MiuixIcons.Lock),
    Superuser(R.string.nav_superuser, MiuixIcons.GridView),
    Logs(R.string.nav_logs, MiuixIcons.Notes),
}

private sealed interface AppDialog {
    data object RootConfirm : AppDialog
    data object RebootConfirm : AppDialog
    data class RevokeConfirm(val row: GrantRow) : AppDialog
}

@Composable
fun S10RootApp(controller: RootController) {
    var tab by rememberSaveable { mutableStateOf(S10Tab.Home) }
    var dialog by remember { mutableStateOf<AppDialog?>(null) }
    BackHandler(enabled = tab != S10Tab.Home) { tab = S10Tab.Home }
    LaunchedEffect(tab) {
        when (tab) {
            S10Tab.Root -> controller.refresh()
            S10Tab.Superuser -> controller.loadGrants()
            else -> Unit
        }
    }

    val tabLabel = stringResource(tab.labelRes)
    val screenTitle = if (tab == S10Tab.Home) stringResource(R.string.app_name) else tabLabel
    val screenSubtitle = when (tab) {
        S10Tab.Home -> stringResource(R.string.home_subtitle)
        S10Tab.Root -> stringResource(R.string.root_subtitle)
        S10Tab.Superuser -> stringResource(R.string.superuser_subtitle)
        S10Tab.Logs -> stringResource(R.string.logs_subtitle)
    }
    val topActions: @Composable RowScope.() -> Unit = {
        when (tab) {
            S10Tab.Home -> IconButton(onClick = { controller.refresh() }) {
                Icon(
                    imageVector = MiuixIcons.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                )
            }
            S10Tab.Logs -> IconButton(onClick = { controller.copyLogs() }) {
                Icon(
                    imageVector = MiuixIcons.Copy,
                    contentDescription = stringResource(R.string.action_copy),
                )
            }
            else -> Unit
        }
    }

    Scaffold(
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = screenTitle,
                largeTitle = screenTitle,
                subtitle = screenSubtitle,
                actions = topActions,
            )
        },
        bottomBar = {
            S10FloatingNavBar(
                current = tab,
                onSelect = { tab = it },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (tab) {
                S10Tab.Home -> HomeScreen(
                    controller = controller,
                    onViewLog = { tab = S10Tab.Logs },
                    onRootClick = { controller.requestRoot { dialog = AppDialog.RootConfirm } },
                    onRebootClick = { controller.requestReboot { dialog = AppDialog.RebootConfirm } },
                )
                S10Tab.Root -> RootScreen(controller)
                S10Tab.Superuser -> SuperuserScreen(controller) { row ->
                    dialog = AppDialog.RevokeConfirm(row)
                }
                S10Tab.Logs -> LogsScreen(controller)
            }
        }
    }

    AppDialogHost(
        dialog = dialog,
        controller = controller,
        onDismiss = { dialog = null },
    )
}

@Composable
private fun S10FloatingNavBar(
    current: S10Tab,
    onSelect: (S10Tab) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            color = MiuixTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.22f)),
            shadowElevation = 10.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                S10Tab.entries.forEach { item ->
                    val selected = item == current
                    val tint = if (selected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                if (selected) MiuixTheme.colorScheme.secondaryContainer else Color.Transparent,
                            )
                            .selectable(
                                selected = selected,
                                onClick = { onSelect(item) },
                                role = Role.Tab,
                            )
                            .padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(23.dp),
                        )
                        Text(
                            text = stringResource(item.labelRes),
                            color = tint,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 2.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun FooterNote() {
    Text(
        text = stringResource(R.string.footer_note),
        style = MiuixTheme.textStyles.footnote2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
    )
}

@Composable
private fun SectionTitle(text: String) {
    SmallTitle(
        text = text,
        modifier = Modifier.padding(top = 6.dp),
        textColor = MiuixTheme.colorScheme.primary,
        insideMargin = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun successColor(): Color = if (isSystemInDarkTheme()) Color(0xFF75D9B2) else Color(0xFF0E7A5B)

@Composable
private fun runningColor(): Color = if (isSystemInDarkTheme()) Color(0xFFF3BE68) else Color(0xFF906000)

@Composable
private fun targetColor(verified: Boolean?): Color = when (verified) {
    true -> successColor()
    false -> MiuixTheme.colorScheme.error
    null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
}

@Composable
private fun targetText(verified: Boolean?): String = stringResource(
    when (verified) {
        true -> R.string.target_supported
        false -> R.string.target_unsupported
        null -> R.string.target_unknown
    },
)

@Composable
private fun logLineColor(line: String): Color = when {
    line.startsWith("[+]") -> successColor()
    line.startsWith("[-]") || line.startsWith("[!]") -> MiuixTheme.colorScheme.error
    line.startsWith("[*]") -> runningColor()
    else -> MiuixTheme.colorScheme.onSurface
}

@Composable
private fun HomeScreen(
    controller: RootController,
    onViewLog: () -> Unit,
    onRootClick: () -> Unit,
    onRebootClick: () -> Unit,
) {
    PageColumn {
        val supported = controller.supported
        val active = controller.isRootActive
        val running = controller.rootState == RootState.RUNNING
        val failed = controller.rootState == RootState.FAILED
        val success = successColor()
        val runningTint = runningColor()
        val error = MiuixTheme.colorScheme.error

        val statusTitle: String
        val statusDesc: String
        val statusColor: Color
        val statusIcon: ImageVector
        val stageText: String
        when {
            running -> {
                statusTitle = stringResource(R.string.status_running)
                statusDesc = stringResource(R.string.root_desc_running)
                statusColor = runningTint
                statusIcon = MiuixIcons.Refresh
                stageText = controller.currentStage.ifEmpty { stringResource(R.string.stage_starting) }
            }
            active -> {
                statusTitle = stringResource(R.string.status_root_active)
                statusDesc = stringResource(R.string.root_desc_rooted)
                statusColor = success
                statusIcon = MiuixIcons.Ok
                stageText = if (controller.rebootInFlight) {
                    stringResource(R.string.stage_rebooting)
                } else {
                    stringResource(R.string.stage_rooted)
                }
            }
            !supported -> {
                statusTitle = stringResource(R.string.status_not_supported)
                statusDesc = stringResource(R.string.root_desc_not_supported)
                statusColor = error
                statusIcon = MiuixIcons.Close
                stageText = stringResource(R.string.stage_not_supported)
            }
            failed -> {
                statusTitle = stringResource(R.string.status_failed)
                statusDesc = stringResource(R.string.root_desc_failed)
                statusColor = error
                statusIcon = MiuixIcons.Close
                stageText = stringResource(R.string.stage_failed_reboot)
            }
            else -> {
                statusTitle = stringResource(R.string.status_ready)
                statusDesc = stringResource(R.string.root_desc_idle)
                statusColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
                statusIcon = MiuixIcons.Lock
                stageText = stringResource(R.string.stage_ready)
            }
        }
        val target = controller.targetVerified()

        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(25.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusTitle,
                        style = MiuixTheme.textStyles.title2,
                        color = if (active || running) statusColor else MiuixTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stageText,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(text = targetText(target), color = targetColor(target))
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = statusDesc,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(16.dp))
            when {
                running -> Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = stringResource(R.string.action_rooting),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                active -> Button(
                    onClick = onRebootClick,
                    enabled = !controller.rebootInFlight,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(
                            if (controller.rebootInFlight) R.string.stage_rebooting else R.string.action_reboot,
                        ),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                !supported -> Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = stringResource(R.string.action_unsupported),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                failed -> Button(
                    onClick = onRootClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = stringResource(R.string.action_try_again),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                else -> Button(
                    onClick = onRootClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = stringResource(R.string.action_root),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }

        if (controller.isS10e) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.s10e_warning_title),
                    style = MiuixTheme.textStyles.title4,
                    color = error,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.s10e_double_root_warning),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }

        SectionTitle(stringResource(R.string.section_device))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatCard(
                label = stringResource(R.string.summary_model_label),
                value = controller.deviceModel,
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = stringResource(R.string.summary_android_label),
                value = controller.androidRelease,
                modifier = Modifier.weight(1f),
            )
        }

        var detailsOpen by rememberSaveable { mutableStateOf(false) }
        Card(
            onClick = { detailsOpen = !detailsOpen },
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.device_details),
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.details_target_label) + ": " + targetText(target),
                        style = MiuixTheme.textStyles.body2,
                        color = targetColor(target),
                    )
                }
                Icon(
                    imageVector = if (detailsOpen) MiuixIcons.ExpandLess else MiuixIcons.ExpandMore,
                    contentDescription = stringResource(
                        if (detailsOpen) R.string.details_hide else R.string.details_show,
                    ),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (detailsOpen) {
                Spacer(Modifier.height(12.dp))
                DetailRow(label = stringResource(R.string.details_model_label), value = controller.deviceModel)
                DetailRow(label = stringResource(R.string.details_build_label), value = controller.displayBuild)
                DetailRow(label = stringResource(R.string.details_kernel_label), value = controller.kernelRelease)
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = stringResource(R.string.details_copy),
                    onClick = { controller.copyDeviceDetails() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        SectionTitle(stringResource(R.string.section_shizuku))
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
        ) {
            val connected = controller.shizukuConnected
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.section_shizuku),
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(
                            if (connected) R.string.shizuku_status_running else R.string.shizuku_status_missing,
                        ),
                        style = MiuixTheme.textStyles.body2,
                        color = if (connected) successColor() else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontWeight = FontWeight.Medium,
                    )
                }
                StatusPill(
                    text = if (connected) {
                        "uid ${controller.shizukuUid}"
                    } else {
                        stringResource(R.string.shizuku_status_missing)
                    },
                    color = if (connected) successColor() else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (connected) {
                    stringResource(R.string.shizuku_info_connected, controller.shizukuUid)
                } else {
                    stringResource(R.string.shizuku_info_missing)
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(8.dp))
            TextButton(
                text = stringResource(R.string.shizuku_open),
                onClick = { controller.openShizuku() },
                modifier = Modifier.align(Alignment.End),
            )
        }

        SectionTitle(stringResource(R.string.section_latest_event))
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
        ) {
            val latest = controller.logLines.lastOrNull { it.isNotBlank() }
            SelectionContainer {
                Text(
                    text = latest ?: stringResource(R.string.latest_event_empty),
                    style = MiuixTheme.textStyles.body2,
                    fontFamily = FontFamily.Monospace,
                    color = if (latest != null) {
                        logLineColor(latest)
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                text = stringResource(R.string.view_log),
                onClick = onViewLog,
                modifier = Modifier.align(Alignment.End),
            )
        }

        FooterNote()
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, insideMargin = PaddingValues(16.dp)) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MiuixTheme.textStyles.title3,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun RootScreen(controller: RootController) {
    var command by rememberSaveable { mutableStateOf("") }
    val terminalScroll = rememberScrollState()
    LaunchedEffect(controller.terminalOutput, terminalScroll.maxValue) {
        terminalScroll.scrollTo(terminalScroll.maxValue)
    }
    PageColumn {
        val active = controller.isRootActive
        val statusColor = if (active) successColor() else MiuixTheme.colorScheme.onSurfaceVariantSummary

        SectionTitle(stringResource(R.string.root_status_title))
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Lock,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (active) R.string.root_status_active else R.string.root_status_inactive,
                        ),
                        style = MiuixTheme.textStyles.title4,
                        color = if (active) statusColor else MiuixTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val detail = if (active) {
                        if (controller.rootPid.isEmpty()) {
                            stringResource(R.string.root_status_detail_active)
                        } else {
                            stringResource(R.string.root_status_detail_active_pid, controller.rootPid)
                        }
                    } else {
                        stringResource(R.string.root_status_detail_inactive)
                    }
                    Text(
                        text = detail,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                IconButton(onClick = { controller.refresh() }) {
                    Icon(
                        imageVector = MiuixIcons.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.root_status_explain),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }

        SectionTitle(stringResource(R.string.section_root_shell))
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
        ) {
            Text(
                text = stringResource(R.string.terminal_hint_help),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(10.dp))
            TextField(
                value = command,
                onValueChange = { command = it },
                modifier = Modifier.fillMaxWidth(),
                insideMargin = DpSize(14.dp, 14.dp),
                label = stringResource(R.string.terminal_hint),
                useLabelAsPlaceholder = true,
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (controller.runTerminal(command)) command = ""
                },
                enabled = !controller.commandRunning && command.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    text = stringResource(R.string.terminal_run),
                    style = MiuixTheme.textStyles.button,
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp, max = 220.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .verticalScroll(terminalScroll)
                    .padding(12.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = controller.terminalOutput.ifEmpty {
                            stringResource(R.string.terminal_empty)
                        },
                        style = MiuixTheme.textStyles.body2,
                        fontFamily = FontFamily.Monospace,
                        color = if (controller.terminalOutput.isEmpty()) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }

        FooterNote()
    }
}

@Composable
private fun SuperuserScreen(
    controller: RootController,
    onRevoke: (GrantRow) -> Unit,
) {
    PageColumn {
        val grants = controller.grants
        if (grants.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Lock,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.grants_empty),
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.grants_hint),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            SectionTitle(stringResource(R.string.section_grants))
            Text(
                text = stringResource(R.string.grants_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            grants.forEach { row ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Lock,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = row.label,
                                style = MiuixTheme.textStyles.title4,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = row.pkg,
                                style = MiuixTheme.textStyles.body2,
                                fontFamily = FontFamily.Monospace,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = row.detail,
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            text = stringResource(R.string.grant_revoke),
                            onClick = { onRevoke(row) },
                            colors = ButtonDefaults.textButtonColors(
                                color = MiuixTheme.colorScheme.errorContainer,
                                textColor = MiuixTheme.colorScheme.onErrorContainer,
                            ),
                        )
                    }
                }
            }
        }

        FooterNote()
    }
}

@Composable
private fun LogsScreen(controller: RootController) {
    val lines = controller.logLines
    if (lines.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.latest_event_empty),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        return
    }
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        itemsIndexed(lines) { _, line ->
            Text(
                text = line.ifEmpty { " " },
                color = logLineColor(line),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AppDialogHost(
    dialog: AppDialog?,
    controller: RootController,
    onDismiss: () -> Unit,
) {
    val active = dialog
    val title = when (active) {
        AppDialog.RootConfirm -> stringResource(R.string.root_confirm_title)
        AppDialog.RebootConfirm -> stringResource(R.string.reboot_title)
        is AppDialog.RevokeConfirm -> stringResource(R.string.revoke_confirm_title)
        null -> null
    }
    val rootConfirmSummary = stringResource(
        R.string.root_confirm_message,
        controller.deviceModel,
        controller.displayBuild,
        controller.kernelRelease,
    ) + if (controller.isS10e) {
        "\n\n" + stringResource(R.string.s10e_double_root_warning)
    } else {
        ""
    }
    val summary = when (active) {
        AppDialog.RootConfirm -> rootConfirmSummary
        AppDialog.RebootConfirm -> stringResource(
            R.string.reboot_message,
            controller.deviceModel,
            controller.displayBuild,
        )
        is AppDialog.RevokeConfirm -> stringResource(
            R.string.revoke_confirm_message,
            active.row.label,
            active.row.uid,
        )
        null -> null
    }
    WindowDialog(
        show = active != null,
        title = title,
        summary = summary,
        largeScreen = true,
        onDismissRequest = onDismiss,
        content = {
            if (active != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    val confirmText = when (active) {
                        AppDialog.RootConfirm -> stringResource(R.string.root_confirm_positive)
                        AppDialog.RebootConfirm -> stringResource(R.string.reboot_confirm)
                        is AppDialog.RevokeConfirm -> stringResource(R.string.grant_revoke_confirm)
                    }
                    val confirmColors = if (active == AppDialog.RootConfirm) {
                        ButtonDefaults.textButtonColorsPrimary()
                    } else {
                        ButtonDefaults.textButtonColors(
                            color = MiuixTheme.colorScheme.errorContainer,
                            textColor = MiuixTheme.colorScheme.onErrorContainer,
                        )
                    }
                    TextButton(
                        text = confirmText,
                        onClick = {
                            val current = active
                            onDismiss()
                            when (current) {
                                AppDialog.RootConfirm -> controller.startRoot()
                                AppDialog.RebootConfirm -> controller.doReboot()
                                is AppDialog.RevokeConfirm -> controller.revokeGrant(current.row.uid)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = confirmColors,
                    )
                }
            }
        },
    )
}
