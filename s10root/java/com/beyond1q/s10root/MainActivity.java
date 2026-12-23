package com.beyond1q.s10root;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import rikka.shizuku.Shizuku;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    private static final String TAG = "S10Root";
    private static final String RUN_LOG_NAME = "s10root-run.log";
    private static final String PAYLOAD_ASSET = "payload.zip";
    private static final int SHIZUKU_PERMISSION_REQUEST = 43499;
    private static final String STORE_DIR = "/sdcard/.s10root-su";
    private static final File GRANTS_FILE = new File(STORE_DIR + "/grants.db");
    private static final String SU_BIN = "/system_ext/bin/su";
    private static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";

    private static final String TARGET_MODEL = "SM-G973U1";
    private static final String TARGET_BUILD = "G973U1UEU9IXE1";
    private static final String TARGET_KERNEL = "4.14.190-25741239-abG973U1UEU9IXE1";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "s10root-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final StringBuilder logBuffer = new StringBuilder();
    private final Object logFileLock = new Object();
    private FileOutputStream logFileOut;

    private boolean permissionRequestPending;
    private boolean rebootInFlight;
    private volatile boolean flowActive;
    private volatile boolean rootActive;
    private volatile String rootPid = "";

    private Shizuku.UserServiceArgs shellServiceArgs;
    private IS10RootShell shellService;
    private boolean shellServiceBound;
    private File stagedPayload;

    private enum RootState { IDLE, RUNNING, SUCCESS, FAILED }

    private RootState rootState = RootState.IDLE;
    private String currentStage = "";

    private static final int SCREEN_HOME = 0;
    private static final int SCREEN_ROOT = 1;
    private static final int SCREEN_LOGS = 2;

    private int currentScreen = SCREEN_HOME;
    private boolean detailsOpen;

    private View rootView;
    private ScrollView homePane;
    private ScrollView rootPane;
    private LinearLayout logsPane;
    private LinearLayout navHome;
    private LinearLayout navRoot;
    private LinearLayout navLogs;
    private View navHomeBar;
    private View navRootBar;
    private View navLogsBar;
    private TextView navHomeLabel;
    private TextView navRootLabel;
    private TextView navLogsLabel;
    private View headerShizukuDot;
    private TextView headerShizukuStatus;
    private View stateDot;
    private TextView stateTitle;
    private LinearLayout targetChip;
    private TextView targetChipText;
    private TextView summaryModel;
    private TextView summaryAndroid;
    private TextView summaryTarget;
    private LinearLayout detailsToggle;
    private TextView detailsArrow;
    private LinearLayout detailsContainer;
    private TextView detailsModel;
    private TextView detailsBuild;
    private TextView detailsKernel;
    private Button copyDetailsButton;
    private TextView rootDesc;
    private TextView stageInfo;
    private Button runButton;
    private Button rebootButton;
    private TextView latestEvent;
    private Button viewLogButton;
    private View shizukuDot;
    private TextView shizukuStatus;
    private TextView shizukuInfo;
    private Button shizukuButton;
    private TextView logView;
    private ScrollView logScroll;
    private Button copyButton;
    private View managerDot;
    private TextView managerStatus;
    private TextView managerDetail;
    private Button refreshButton;
    private EditText commandInput;
    private Button runCommandButton;
    private TextView terminalOutput;
    private LinearLayout grantsContainer;
    private TextView emptyGrants;

    private final Shizuku.OnBinderReceivedListener binderListener = () -> {
        appendLog("[app] Shizuku binder ready uid=" + safeShizukuUid());
        ui.post(this::updateShizukuUi);
    };

    private final Shizuku.OnBinderDeadListener binderDeadListener = () -> {
        appendLog("[!] Shizuku binder dead");
        ui.post(this::updateShizukuUi);
    };

    private final Shizuku.OnRequestPermissionResultListener permissionListener =
            (requestCode, grantResult) -> {
                if (requestCode != SHIZUKU_PERMISSION_REQUEST) {
                    return;
                }
                permissionRequestPending = false;
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    appendLog("[+] Shizuku permission granted");
                    beginShellRun();
                } else {
                    appendLog("[-] Shizuku shell permission denied");
                    flowActive = false;
                    rootState = RootState.FAILED;
                    keepScreenOn(false);
                    applyRootUi();
                }
            };

    private final ServiceConnection shellServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            shellService = IS10RootShell.Stub.asInterface(service);
            appendLog("[+] Shizuku shell service connected uid=" + safeShizukuUid());
            worker.execute(() -> sendPayloadToShell(shellService));
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            shellService = null;
            shellServiceBound = false;
            if (flowActive) {
                appendLog("[-] Shizuku shell service disconnected");
                finishRun(1);
            }
        }
    };

    private final IS10RootCallback shellCallback = new IS10RootCallback.Stub() {
        @Override
        public void onOutput(String line) {
            appendLog(line);
            if (line != null && line.startsWith("[*] ")) {
                ui.post(() -> {
                    currentStage = line;
                    if (rootState == RootState.RUNNING) {
                        stageInfo.setText(line);
                    }
                });
            }
        }

        @Override
        public void onExit(int code) {
            finishRun(code);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        setupSystemBars();
        bindViews();
        applyWindowInsetsPadding();
        updateDetailsToggle();

        updateDeviceInfo();
        applyTargetStatus();
        showScreen(SCREEN_HOME);
        applyRootUi();
        updateManagerUi();
        updateShizukuUi();

        shellServiceArgs = new Shizuku.UserServiceArgs(
                new ComponentName(this, ShellUserService.class))
                .tag("s10root-shell")
                .version(2)
                .processNameSuffix("shell")
                .daemon(false);
        Shizuku.addBinderReceivedListenerSticky(binderListener);
        Shizuku.addBinderDeadListener(binderDeadListener);
        Shizuku.addRequestPermissionResultListener(permissionListener);

        loadPreviousLog();
        openRunLog();
        appendLog("==== S10 Root - temporary memory-only root ====");
        String mismatch = targetMismatch();
        if (mismatch != null) {
            appendLog("[-] " + mismatch);
        }
        appendLog("[*] ready (Shizuku bridge + built-in root manager)");

        wireClicks();
        checkRootState(false);
        loadGrants();
    }

    private void bindViews() {
        rootView = findViewById(R.id.root);
        homePane = findViewById(R.id.homePane);
        rootPane = findViewById(R.id.rootPane);
        logsPane = findViewById(R.id.logsPane);
        navHome = findViewById(R.id.navHome);
        navRoot = findViewById(R.id.navRoot);
        navLogs = findViewById(R.id.navLogs);
        navHomeBar = findViewById(R.id.navHomeBar);
        navRootBar = findViewById(R.id.navRootBar);
        navLogsBar = findViewById(R.id.navLogsBar);
        navHomeLabel = findViewById(R.id.navHomeLabel);
        navRootLabel = findViewById(R.id.navRootLabel);
        navLogsLabel = findViewById(R.id.navLogsLabel);
        headerShizukuDot = findViewById(R.id.headerShizukuDot);
        headerShizukuStatus = findViewById(R.id.headerShizukuStatus);
        stateDot = findViewById(R.id.stateDot);
        stateTitle = findViewById(R.id.stateTitle);
        targetChip = findViewById(R.id.targetChip);
        targetChipText = findViewById(R.id.targetChipText);
        summaryModel = findViewById(R.id.summaryModel);
        summaryAndroid = findViewById(R.id.summaryAndroid);
        summaryTarget = findViewById(R.id.summaryTarget);
        detailsToggle = findViewById(R.id.detailsToggle);
        detailsArrow = findViewById(R.id.detailsArrow);
        detailsContainer = findViewById(R.id.detailsContainer);
        detailsModel = findViewById(R.id.detailsModel);
        detailsBuild = findViewById(R.id.detailsBuild);
        detailsKernel = findViewById(R.id.detailsKernel);
        copyDetailsButton = findViewById(R.id.copyDetailsButton);
        rootDesc = findViewById(R.id.rootDesc);
        stageInfo = findViewById(R.id.stageInfo);
        runButton = findViewById(R.id.runButton);
        rebootButton = findViewById(R.id.rebootButton);
        latestEvent = findViewById(R.id.latestEvent);
        viewLogButton = findViewById(R.id.viewLogButton);
        shizukuDot = findViewById(R.id.shizukuDot);
        shizukuStatus = findViewById(R.id.shizukuStatus);
        shizukuInfo = findViewById(R.id.shizukuInfo);
        shizukuButton = findViewById(R.id.shizukuButton);
        logView = findViewById(R.id.logView);
        logScroll = findViewById(R.id.logScroll);
        copyButton = findViewById(R.id.copyButton);
        managerDot = findViewById(R.id.managerDot);
        managerStatus = findViewById(R.id.managerStatus);
        managerDetail = findViewById(R.id.managerDetail);
        refreshButton = findViewById(R.id.refreshButton);
        commandInput = findViewById(R.id.commandInput);
        runCommandButton = findViewById(R.id.runCommandButton);
        terminalOutput = findViewById(R.id.terminalOutput);
        grantsContainer = findViewById(R.id.grantsContainer);
        emptyGrants = findViewById(R.id.emptyGrants);
    }

    private void wireClicks() {
        navHome.setOnClickListener(v -> showScreen(SCREEN_HOME));
        navRoot.setOnClickListener(v -> {
            showScreen(SCREEN_ROOT);
            checkRootState(true);
            loadGrants();
        });
        navLogs.setOnClickListener(v -> showScreen(SCREEN_LOGS));
        runButton.setOnClickListener(v -> confirmRootAction());
        rebootButton.setOnClickListener(v -> confirmReboot());
        copyButton.setOnClickListener(v -> copyLogs());
        viewLogButton.setOnClickListener(v -> showScreen(SCREEN_LOGS));
        detailsToggle.setOnClickListener(v -> toggleDetails());
        copyDetailsButton.setOnClickListener(v -> copyDeviceDetails());
        shizukuButton.setOnClickListener(v -> openShizuku());
        refreshButton.setOnClickListener(v -> {
            checkRootState(true);
            updateShizukuUi();
            loadGrants();
        });
        runCommandButton.setOnClickListener(v -> runTerminal());
    }

    private void showScreen(int screen) {
        currentScreen = screen;
        homePane.setVisibility(screen == SCREEN_HOME ? View.VISIBLE : View.GONE);
        rootPane.setVisibility(screen == SCREEN_ROOT ? View.VISIBLE : View.GONE);
        logsPane.setVisibility(screen == SCREEN_LOGS ? View.VISIBLE : View.GONE);
        setNavItem(navHome, navHomeLabel, navHomeBar, screen == SCREEN_HOME);
        setNavItem(navRoot, navRootLabel, navRootBar, screen == SCREEN_ROOT);
        setNavItem(navLogs, navLogsLabel, navLogsBar, screen == SCREEN_LOGS);
        if (screen == SCREEN_ROOT) {
            updateManagerUi();
        } else if (screen == SCREEN_HOME) {
            updateShizukuUi();
        }
    }

    private void setNavItem(View item, TextView label, View indicator, boolean selected) {
        item.setSelected(selected);
        label.setTextColor(getColor(selected ? R.color.accent : R.color.text_secondary));
        label.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        indicator.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
    }

    private void toggleDetails() {
        detailsOpen = !detailsOpen;
        detailsContainer.setVisibility(detailsOpen ? View.VISIBLE : View.GONE);
        detailsArrow.setText(detailsOpen ? "▴" : "▾");
        updateDetailsToggle();
    }

    private void updateDetailsToggle() {
        detailsToggle.setContentDescription(getString(detailsOpen ? R.string.details_hide : R.string.details_show));
    }

    private void copyDeviceDetails() {
        Boolean verified = targetVerified();
        String details = getString(R.string.details_model_label) + ": " + Build.MODEL + "\n"
                + getString(R.string.summary_android_label) + ": " + Build.VERSION.RELEASE + "\n"
                + getString(R.string.details_build_label) + ": " + displayBuild() + "\n"
                + getString(R.string.details_kernel_label) + ": " + kernelRelease() + "\n"
                + getString(R.string.details_target_label) + ": "
                + getString(verified == null ? R.string.target_unknown
                        : verified ? R.string.target_supported : R.string.target_unsupported);
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("s10-device-details", details));
            Toast.makeText(this, R.string.details_copied, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, R.string.details_copy_failed, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onBackPressed() {
        if (currentScreen != SCREEN_HOME) {
            showScreen(SCREEN_HOME);
            return;
        }
        super.onBackPressed();
    }

    private void setupSystemBars() {
        Window window = getWindow();
        int barColor = getColor(R.color.status_bar);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(barColor);
        window.setNavigationBarColor(getColor(R.color.nav_bar));
        window.setStatusBarContrastEnforced(false);
        window.setNavigationBarContrastEnforced(false);
        WindowInsetsController controller = window.getInsetsController();
        if (controller != null) {
            int lightStatus = getResources().getBoolean(R.bool.window_light_status_bar) ? WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS : 0;
            int lightNav = getResources().getBoolean(R.bool.window_light_navigation_bar) ? WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0;
            controller.setSystemBarsAppearance(lightStatus | lightNav, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
    }

    private void applyWindowInsetsPadding() {
        rootView.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });
        rootView.requestApplyInsets();
    }

    private void updateDeviceInfo() {
        summaryModel.setText(Build.MODEL);
        summaryAndroid.setText(Build.VERSION.RELEASE);
        detailsModel.setText(Build.MODEL);
        detailsBuild.setText(displayBuild());
        detailsKernel.setText(kernelRelease());
    }

    private void applyTargetStatus() {
        Boolean verified = targetVerified();
        int color = getColor(verified == null ? R.color.text_muted
                : verified ? R.color.status_success : R.color.status_error);
        int bg = getColor(verified == null ? R.color.status_idle_bg
                : verified ? R.color.status_success_bg : R.color.status_error_bg);
        String text = getString(verified == null ? R.string.target_unknown
                : verified ? R.string.target_supported : R.string.target_unsupported);
        targetChipText.setText(text);
        targetChipText.setTextColor(color);
        tintBackground(targetChip, bg);
        summaryTarget.setText(text);
        summaryTarget.setTextColor(color);
    }

    private Boolean targetVerified() {
        if (!TARGET_MODEL.equals(Build.MODEL)) return Boolean.FALSE;
        if (Build.DISPLAY == null || !Build.DISPLAY.contains(TARGET_BUILD)) return Boolean.FALSE;
        String kr = kernelRelease();
        if ("unknown".equals(kr)) return null;
        return TARGET_KERNEL.equals(kr) ? Boolean.TRUE : Boolean.FALSE;
    }

    private static String displayBuild() {
        return Build.DISPLAY == null || Build.DISPLAY.trim().isEmpty() ? "unknown" : Build.DISPLAY;
    }

    private String targetMismatch() {
        if (!TARGET_MODEL.equals(Build.MODEL)) return "Unsupported model: " + Build.MODEL;
        if (Build.DISPLAY == null || !Build.DISPLAY.contains(TARGET_BUILD)) return "Unsupported build: " + Build.DISPLAY;
        String kr = kernelRelease();
        if (!"unknown".equals(kr) && !TARGET_KERNEL.equals(kr)) return "Unsupported kernel: " + kr;
        return null;
    }

    private static String kernelRelease() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/version"))) {
            String line = r.readLine();
            if (line != null) {
                String[] parts = line.split("\\s+");
                if (parts.length >= 3) return parts[2];
            }
        } catch (Throwable ignored) {}
        try {
            Process p = new ProcessBuilder("uname", "-r").redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                String line = r.readLine();
                if (line != null && !line.trim().isEmpty()) return line.trim();
            }
        } catch (Throwable ignored) {}
        return "unknown";
    }

    private void applyRootUi() {
        boolean supported = targetMismatch() == null;
        int stateColor;
        int titleColor;
        String title;
        if (rootState == RootState.RUNNING) {
            stateColor = getColor(R.color.status_running);
            titleColor = stateColor;
            title = getString(R.string.status_running);
            rootDesc.setText(R.string.root_desc_running);
            runButton.setVisibility(View.VISIBLE);
            runButton.setText(R.string.action_rooting);
            runButton.setEnabled(false);
            rebootButton.setVisibility(View.GONE);
            stageInfo.setText(currentStage.isEmpty() ? getString(R.string.stage_starting) : currentStage);
        } else if (rootActive || rootState == RootState.SUCCESS) {
            stateColor = getColor(R.color.status_success);
            titleColor = stateColor;
            title = getString(R.string.status_root_active);
            rootDesc.setText(R.string.root_desc_rooted);
            runButton.setVisibility(View.GONE);
            runButton.setEnabled(false);
            rebootButton.setVisibility(View.VISIBLE);
            rebootButton.setEnabled(true);
            stageInfo.setText(R.string.stage_rooted);
        } else if (!supported) {
            stateColor = getColor(R.color.status_error);
            titleColor = stateColor;
            title = getString(R.string.status_not_supported);
            rootDesc.setText(R.string.root_desc_not_supported);
            runButton.setVisibility(View.VISIBLE);
            runButton.setText(R.string.action_unsupported);
            runButton.setEnabled(false);
            rebootButton.setVisibility(View.GONE);
            stageInfo.setText(R.string.stage_not_supported);
        } else if (rootState == RootState.FAILED) {
            stateColor = getColor(R.color.status_error);
            titleColor = stateColor;
            title = getString(R.string.status_failed);
            rootDesc.setText(R.string.root_desc_failed);
            runButton.setVisibility(View.VISIBLE);
            runButton.setText(R.string.action_try_again);
            runButton.setEnabled(true);
            rebootButton.setVisibility(View.GONE);
            stageInfo.setText(R.string.stage_failed_reboot);
        } else {
            stateColor = getColor(R.color.status_idle);
            titleColor = getColor(R.color.text_primary);
            title = getString(R.string.status_ready);
            rootDesc.setText(R.string.root_desc_idle);
            runButton.setVisibility(View.VISIBLE);
            runButton.setText(R.string.action_root);
            runButton.setEnabled(true);
            rebootButton.setVisibility(View.GONE);
            stageInfo.setText(R.string.stage_ready);
        }
        stateTitle.setText(title);
        stateTitle.setTextColor(titleColor);
        tintStatusDot(stateDot, stateColor);
        runButton.setBackgroundResource(R.drawable.bg_button_primary);
        rebootButton.setBackgroundResource(R.drawable.bg_button_danger_outline);
        runButton.setBackgroundTintList(null);
        rebootButton.setBackgroundTintList(null);
        updateManagerUi();
    }

    private void updateManagerUi() {
        boolean active = rootActive;
        int color = getColor(active ? R.color.status_success : R.color.status_idle);
        managerStatus.setText(active ? R.string.manager_root_active : R.string.manager_root_inactive);
        managerStatus.setTextColor(color);
        tintStatusDot(managerDot, color);
        if (active) {
            String pid = rootPid;
            managerDetail.setText(pid == null || pid.isEmpty()
                    ? getString(R.string.manager_detail_active)
                    : getString(R.string.manager_detail_active_pid, pid));
        } else {
            managerDetail.setText(R.string.manager_detail_inactive);
        }
    }

    private void updateShizukuUi() {
        try {
            if (!Shizuku.pingBinder()) {
                setShizukuUi(false, -1, R.string.shizuku_info_missing);
                return;
            }
            int uid = Shizuku.getUid();
            setShizukuUi(true, uid, 0);
        } catch (Throwable t) {
            setShizukuUi(false, -1, R.string.shizuku_info_missing);
        }
    }

    private void setShizukuUi(boolean connected, int uid, int infoRes) {
        int color = getColor(connected ? R.color.status_success : R.color.text_secondary);
        int dotColor = getColor(connected ? R.color.status_success : R.color.status_idle);
        int statusRes = connected ? R.string.shizuku_status_running : R.string.shizuku_status_missing;
        shizukuStatus.setText(statusRes);
        shizukuStatus.setTextColor(color);
        headerShizukuStatus.setText(statusRes);
        headerShizukuStatus.setTextColor(color);
        tintStatusDot(shizukuDot, dotColor);
        tintStatusDot(headerShizukuDot, dotColor);
        shizukuInfo.setText(connected ? getString(R.string.shizuku_info_connected, uid) : getString(infoRes));
        shizukuInfo.setTextColor(getColor(R.color.text_secondary));
    }

    private void openShizuku() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(SHIZUKU_PACKAGE);
            if (intent == null) {
                Toast.makeText(this, R.string.shizuku_open_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(this, R.string.shizuku_open_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isShizukuReady() {
        try {
            if (!Shizuku.pingBinder()) {
                appendLog("[!] Shizuku is not running; start it with Wireless debugging first");
                updateShizukuUi();
                return false;
            }
            if (Shizuku.isPreV11()) {
                appendLog("[-] Shizuku API is too old for the shell user service");
                return false;
            }
            return true;
        } catch (Throwable t) {
            appendLog("[-] Shizuku unavailable: " + message(t));
            return false;
        }
    }

    private int safeShizukuUid() {
        try {
            return Shizuku.getUid();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private void confirmRootAction() {
        if (rootState == RootState.RUNNING || permissionRequestPending) return;
        String mismatch = targetMismatch();
        if (mismatch != null) {
            appendLog("[-] " + mismatch);
            rootState = RootState.FAILED;
            applyRootUi();
            return;
        }
        if (rootActive) {
            appendLog("[*] root is already active");
            checkRootState(true);
            return;
        }
        if (!isShizukuReady()) return;
        showConfirmDialog(R.string.root_confirm_title,
                getString(R.string.root_confirm_message, Build.MODEL, displayBuild(), kernelRelease()),
                R.string.root_confirm_positive, false, this::startRoot);
    }

    private void showConfirmDialog(int titleRes, String message, int confirmRes, boolean destructive, Runnable onConfirm) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_confirm);
        TextView title = dialog.findViewById(R.id.dialogTitle);
        TextView body = dialog.findViewById(R.id.dialogMessage);
        Button cancel = dialog.findViewById(R.id.dialogCancel);
        Button confirm = dialog.findViewById(R.id.dialogConfirm);
        title.setText(titleRes);
        body.setText(message);
        confirm.setText(confirmRes);
        confirm.setBackgroundResource(destructive ? R.drawable.bg_button_danger_outline : R.drawable.bg_button_primary);
        confirm.setTextColor(getColor(destructive ? R.color.status_error : R.color.on_accent));
        cancel.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> {
            dialog.dismiss();
            onConfirm.run();
        });
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dialog.show();
        window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.CENTER);
        }
    }

    private void startRoot() {
        if (rootState == RootState.RUNNING || permissionRequestPending) return;
        String mismatch = targetMismatch();
        if (mismatch != null) {
            appendLog("[-] " + mismatch);
            rootState = RootState.FAILED;
            applyRootUi();
            return;
        }
        if (rootActive) {
            appendLog("[*] root is already active");
            checkRootState(true);
            return;
        }
        if (!isShizukuReady()) return;
        rootState = RootState.RUNNING;
        currentStage = getString(R.string.stage_starting);
        keepScreenOn(true);
        applyRootUi();
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                beginShellRun();
                return;
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                appendLog("[!] Open Shizuku and allow S10 Root shell permission");
                rootState = RootState.IDLE;
                keepScreenOn(false);
                applyRootUi();
                return;
            }
            permissionRequestPending = true;
            appendLog("[*] requesting Shizuku shell permission");
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST);
        } catch (Throwable t) {
            appendLog("[-] Shizuku permission check failed: " + message(t));
            flowActive = false;
            keepScreenOn(false);
            rootState = RootState.FAILED;
            applyRootUi();
        }
    }

    private void beginShellRun() {
        if (flowActive) return;
        flowActive = true;
        appendLog("==== root flow start ====");
        worker.execute(() -> {
            try {
                stagedPayload = new File(getFilesDir(), PAYLOAD_ASSET);
                copyAsset(PAYLOAD_ASSET, stagedPayload);
                appendLog("[*] payload ready (" + stagedPayload.length() + " bytes)");
                appendLog("[*] binding Shizuku shell user service");
                ui.post(this::bindShellUserService);
            } catch (Throwable t) {
                appendLog("[-] prepare payload failed: " + message(t));
                finishRun(1);
            }
        });
    }

    private void bindShellUserService() {
        if (!flowActive) return;
        try {
            shellServiceBound = true;
            Shizuku.bindUserService(shellServiceArgs, shellServiceConnection);
        } catch (Throwable t) {
            shellServiceBound = false;
            appendLog("[-] bind Shizuku shell service failed: " + message(t));
            finishRun(1);
        }
    }

    private void sendPayloadToShell(IS10RootShell remote) {
        if (remote == null || !flowActive) return;
        try (ParcelFileDescriptor payload = ParcelFileDescriptor.open(
                stagedPayload, ParcelFileDescriptor.MODE_READ_ONLY)) {
            remote.run(payload, shellCallback);
            appendLog("[*] payload sent; shell service running");
        } catch (Throwable t) {
            appendLog("[-] start shell service failed: " + message(t));
            finishRun(1);
        }
    }

    private void finishRun(int code) {
        ui.post(() -> {
            flowActive = false;
            keepScreenOn(false);
            appendLog("exit code=" + code);
            if (shellServiceBound && shellServiceArgs != null) {
                try {
                    Shizuku.unbindUserService(shellServiceArgs, shellServiceConnection, true);
                } catch (Throwable ignored) {}
                shellServiceBound = false;
                shellService = null;
            }
            rootState = code == 0 ? RootState.SUCCESS : RootState.FAILED;
            currentStage = "";
            appendLog(code == 0 ? "==== root flow done ====" : "==== root flow failed ====");
            applyRootUi();
            checkRootState(false);
            loadGrants();
        });
    }

    private void checkRootState(boolean announce) {
        worker.execute(() -> {
            SuResult r = runSu("id; cat /dev/.s10root/su.pid 2>/dev/null", 15000);
            final boolean active = r.code == 0 && r.output.startsWith("uid=0");
            String pid = "";
            String[] lines = r.output.split("\r?\n");
            if (lines.length > 1) {
                pid = lines[1].trim();
            }
            final String finalPid = pid;
            ui.post(() -> {
                rootActive = active;
                rootPid = finalPid;
                if (!flowActive) {
                    if (active) {
                        rootState = RootState.SUCCESS;
                    } else if (rootState != RootState.FAILED) {
                        rootState = RootState.IDLE;
                    }
                }
                applyRootUi();
                updateManagerUi();
                if (announce) {
                    appendLog(active ? "[+] root is active" : "[-] root is not active");
                }
            });
        });
    }

    private static final class SuResult {
        final int code;
        final String output;
        SuResult(int code, String output) {
            this.code = code;
            this.output = output == null ? "" : output;
        }
    }

    private SuResult runSu(String command, long timeoutSec) {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(SU_BIN, "-c", command);
            builder.redirectErrorStream(true);
            process = builder.start();
            process.getOutputStream().close();
            final InputStream in = process.getInputStream();
            final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            Thread reader = new Thread(() -> {
                byte[] buf = new byte[4096];
                try {
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        buffer.write(buf, 0, n);
                    }
                } catch (IOException ignored) {}
            }, "s10root-su-read");
            reader.setDaemon(true);
            reader.start();
            boolean done = process.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!done) {
                process.destroyForcibly();
                return new SuResult(124, "command timed out");
            }
            reader.join(1500);
            return new SuResult(process.exitValue(), new String(buffer.toByteArray(), StandardCharsets.UTF_8));
        } catch (Throwable t) {
            return new SuResult(127, message(t));
        } finally {
            if (process != null) {
                try { process.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    private void runTerminal() {
        String cmd = commandInput.getText() == null ? "" : commandInput.getText().toString().trim();
        if (cmd.isEmpty()) return;
        if (!rootActive) {
            appendTerminal(getString(R.string.terminal_not_rooted));
            appendLog("[-] " + getString(R.string.terminal_not_rooted));
            checkRootState(false);
            return;
        }
        commandInput.setText("");
        appendTerminal("$ " + cmd);
        runCommandButton.setEnabled(false);
        worker.execute(() -> {
            SuResult r = runSu(cmd, 30);
            final String out = r.output;
            final int code = r.code;
            ui.post(() -> {
                if (!out.trim().isEmpty()) {
                    appendTerminal(out.trim());
                }
                appendTerminal("[exit " + code + "]");
                runCommandButton.setEnabled(true);
                loadGrants();
            });
        });
    }

    private void appendTerminal(String text) {
        CharSequence cur = terminalOutput.getText();
        if (cur != null && cur.toString().equals(getString(R.string.terminal_empty))) {
            terminalOutput.setText(text);
        } else {
            terminalOutput.append("\n" + text);
        }
    }

    private void loadGrants() {
        worker.execute(() -> {
            final List<String[]> rows = readGrants();
            final List<GrantRow> display = new ArrayList<>();
            PackageManager pm = getPackageManager();
            for (String[] row : rows) {
                int uid;
                long until;
                int policy;
                try {
                    uid = Integer.parseInt(row[0]);
                    policy = Integer.parseInt(row[1]);
                    until = row.length > 2 ? Long.parseLong(row[2]) : 0L;
                } catch (Throwable t) {
                    continue;
                }
                if (until > 0 && until * 1000L <= System.currentTimeMillis()) {
                    continue;
                }
                String label = "UID " + uid;
                String pkg = "uid " + uid;
                try {
                    String[] pkgs = pm.getPackagesForUid(uid);
                    if (pkgs != null && pkgs.length > 0) {
                        pkg = pkgs[0];
                        ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
                        CharSequence cs = info.loadLabel(pm);
                        if (cs != null && cs.length() > 0) label = cs.toString();
                    }
                } catch (Throwable ignored) {}
                String policyText = getString(policy == 1 ? R.string.grant_deny : R.string.grant_allow);
                String expiry;
                if (until <= 0) {
                    expiry = getString(R.string.grant_forever);
                } else {
                    expiry = getString(R.string.grant_until,
                            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new Date(until * 1000L)));
                }
                display.add(new GrantRow(uid, label, pkg, policyText + ", " + expiry));
            }
            ui.post(() -> renderGrants(display));
        });
    }

    private static final class GrantRow {
        final int uid;
        final String label;
        final String pkg;
        final String detail;
        GrantRow(int uid, String label, String pkg, String detail) {
            this.uid = uid;
            this.label = label;
            this.pkg = pkg;
            this.detail = detail;
        }
    }

    private void renderGrants(List<GrantRow> rows) {
        grantsContainer.removeAllViews();
        if (rows.isEmpty()) {
            emptyGrants.setVisibility(View.VISIBLE);
            return;
        }
        emptyGrants.setVisibility(View.GONE);
        for (GrantRow row : rows) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(android.view.Gravity.CENTER_VERTICAL);
            item.setPadding(0, dp(12), 0, dp(8));

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            textCol.setLayoutParams(lp);

            TextView name = new TextView(this);
            name.setText(row.label);
            name.setTextColor(getColor(R.color.text_primary));
            name.setTextSize(14f);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            textCol.addView(name);

            TextView sub = new TextView(this);
            sub.setText(row.pkg + ", " + row.detail);
            sub.setTypeface(Typeface.MONOSPACE);
            sub.setTextColor(getColor(R.color.text_secondary));
            sub.setTextSize(11.5f);
            textCol.addView(sub);
            item.addView(textCol);

            Button revoke = new Button(this);
            revoke.setText(R.string.grant_revoke);
            revoke.setAllCaps(false);
            revoke.setTextSize(12f);
            revoke.setTextColor(getColor(R.color.status_error));
            revoke.setBackgroundResource(R.drawable.bg_button_secondary);
            revoke.setMinWidth(0);
            revoke.setMinHeight(0);
            revoke.setPadding(dp(12), 0, dp(12), 0);
            revoke.setStateListAnimator(null);
            revoke.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)));
            revoke.setOnClickListener(v -> confirmRevokeGrant(row));
            item.addView(revoke);

            grantsContainer.addView(item);
        }
    }

    private List<String[]> readGrants() {
        List<String[]> rows = new ArrayList<>();
        if (!GRANTS_FILE.isFile()) return rows;
        try (BufferedReader r = new BufferedReader(new FileReader(GRANTS_FILE))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\\|");
                if (parts.length >= 2) rows.add(parts);
            }
        } catch (Throwable ignored) {}
        return rows;
    }

    private void confirmRevokeGrant(GrantRow row) {
        showConfirmDialog(R.string.revoke_confirm_title,
                getString(R.string.revoke_confirm_message, row.label, row.uid),
                R.string.grant_revoke_confirm, true, () -> revokeGrant(row.uid));
    }

    private void revokeGrant(int uid) {
        worker.execute(() -> {
            boolean ok = false;
            try {
                List<String> keep = new ArrayList<>();
                if (GRANTS_FILE.isFile()) {
                    try (BufferedReader r = new BufferedReader(new FileReader(GRANTS_FILE))) {
                        String line;
                        while ((line = r.readLine()) != null) {
                            String t = line.trim();
                            if (t.isEmpty() || t.startsWith("#")) continue;
                            String[] parts = t.split("\\|");
                            if (parts.length > 0 && parts[0].equals(String.valueOf(uid))) continue;
                            keep.add(t);
                        }
                    }
                }
                File dir = GRANTS_FILE.getParentFile();
                File tmp = new File(dir, "grants.tmp");
                try (FileOutputStream out = new FileOutputStream(tmp, false)) {
                    out.write("# s10root-su-grants-v1\n".getBytes(StandardCharsets.UTF_8));
                    for (String line : keep) {
                        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    }
                    out.flush();
                    out.getFD().sync();
                }
                if (GRANTS_FILE.exists()) GRANTS_FILE.delete();
                ok = tmp.renameTo(GRANTS_FILE);
            } catch (Throwable ignored) {}
            final boolean success = ok;
            ui.post(() -> {
                Toast.makeText(this, success ? R.string.grant_revoked : R.string.grant_revoke_failed, Toast.LENGTH_SHORT).show();
                loadGrants();
            });
        });
    }

    private void copyAsset(String assetName, File dst) throws IOException {
        try (InputStream in = getAssets().open(assetName);
             OutputStream out = new FileOutputStream(dst, false)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            if (out instanceof FileOutputStream) {
                ((FileOutputStream) out).getFD().sync();
            }
        }
    }

    private void confirmReboot() {
        if (rebootInFlight) return;
        showConfirmDialog(R.string.reboot_title,
                getString(R.string.reboot_message, Build.MODEL, displayBuild()),
                R.string.reboot_confirm, true, this::doReboot);
    }

    private void doReboot() {
        if (rebootInFlight) return;
        rebootInFlight = true;
        applyRootUi();
        stageInfo.setText(R.string.stage_rebooting);
        appendLog("[*] rebooting phone; root will be gone after restart");
        worker.execute(() -> {
            runSu("reboot", 5);
            ui.post(() -> {
                rebootInFlight = false;
                appendLog("[*] reboot requested");
                applyRootUi();
            });
        });
    }

    private void copyLogs() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("s10root-log", logBuffer.toString()));
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, R.string.copy_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void keepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void loadPreviousLog() {
        File f = new File(getFilesDir(), RUN_LOG_NAME);
        if (!f.isFile()) return;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String line;
            int n = 0;
            StringBuilder prev = new StringBuilder();
            while ((line = r.readLine()) != null && n < 300) {
                prev.append(line).append('\n');
                n++;
            }
            if (prev.length() > 0) {
                logBuffer.append(prev);
                logView.setText(prev.toString());
                String[] lines = prev.toString().split("\r?\n");
                for (int i = lines.length - 1; i >= 0; i--) {
                    if (!lines[i].trim().isEmpty()) {
                        latestEvent.setText(lines[i]);
                        break;
                    }
                }
                scrollLogToBottom();
            }
        } catch (Throwable ignored) {}
    }

    private void openRunLog() {
        try {
            logFileOut = new FileOutputStream(new File(getFilesDir(), RUN_LOG_NAME), false);
        } catch (Throwable ignored) {
            logFileOut = null;
        }
    }

    private CharSequence colorize(String line) {
        int color = -1;
        if (line.startsWith("[+]")) color = getColor(R.color.status_success);
        else if (line.startsWith("[-]") || line.startsWith("[!]")) color = getColor(R.color.status_error);
        else if (line.startsWith("[*]")) color = getColor(R.color.status_running);
        if (color == -1) return line;
        SpannableStringBuilder sb = new SpannableStringBuilder(line);
        sb.setSpan(new ForegroundColorSpan(color), 0, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private void appendLog(String line) {
        final String msg = line == null ? "" : line;
        synchronized (logBuffer) {
            logBuffer.append(msg).append('\n');
        }
        synchronized (logFileLock) {
            if (logFileOut != null) {
                try {
                    logFileOut.write((msg + "\n").getBytes(StandardCharsets.UTF_8));
                    logFileOut.flush();
                } catch (Throwable ignored) {}
            }
        }
        final CharSequence display = colorize(msg);
        ui.post(() -> {
            logView.append(display);
            logView.append("\n");
            if (!msg.trim().isEmpty()) {
                latestEvent.setText(display);
            }
            scrollLogToBottom();
        });
    }

    private void scrollLogToBottom() {
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void tintStatusDot(View view, int color) {
        if (view.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) view.getBackground().mutate()).setColor(color);
        }
    }

    private void tintBackground(View view, int color) {
        if (view.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) view.getBackground().mutate()).setColor(color);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String message(Throwable t) {
        if (t == null) return "unknown error";
        String msg = t.getMessage();
        return (msg == null || msg.trim().isEmpty()) ? t.getClass().getSimpleName() : msg.trim();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateShizukuUi();
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(binderListener);
        Shizuku.removeBinderDeadListener(binderDeadListener);
        Shizuku.removeRequestPermissionResultListener(permissionListener);
        if (shellService != null) {
            try { shellService.stop(); } catch (Throwable ignored) {}
        }
        if (shellServiceBound && shellServiceArgs != null) {
            try { Shizuku.unbindUserService(shellServiceArgs, shellServiceConnection, true); } catch (Throwable ignored) {}
        }
        ui.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        synchronized (logFileLock) {
            if (logFileOut != null) {
                try { logFileOut.flush(); logFileOut.close(); } catch (IOException ignored) {}
                logFileOut = null;
            }
        }
        super.onDestroy();
    }
}
