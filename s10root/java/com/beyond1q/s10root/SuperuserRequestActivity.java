package com.beyond1q.s10root;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Superuser request dialog for the built-in root daemon. It writes the
 * decision straight to /sdcard/.s10root-su/resp/<nonce>; the root daemon
 * records the persistent grant and starts or denies the command.
 */
public final class SuperuserRequestActivity extends Activity {
    private static final Pattern NONCE_PATTERN = Pattern.compile("[0-9a-f]{16,64}");
    private static final Pattern PACKAGE_PATTERN = Pattern.compile("[A-Za-z0-9._]+");
    private static final int[] DURATION_SECONDS = {
            0, 600, 1200, 1800, 3600, 7200, 14400, 28800, 43200, 86400
    };
    private static final long REQUEST_TIMEOUT_MS = 85_000L;
    private static final File STORE_DIR = new File("/sdcard/.s10root-su");

    private final Handler ui = new Handler(Looper.getMainLooper());

    private String nonce;
    private int uid;
    private String packageName;
    private boolean decided;

    private Button denyButton;
    private Button grantButton;
    private Spinner durationSpinner;

    private final Runnable timeout = () -> {
        if (!decided) {
            decide("DENY");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_superuser_request);

        Intent intent = getIntent();
        String n = intent == null ? null : intent.getStringExtra("nonce");
        int u = intent == null ? -1 : intent.getIntExtra("uid", -1);
        String p = intent == null ? null : intent.getStringExtra("pkg");
        if (n == null || !NONCE_PATTERN.matcher(n).matches() || u < 0) {
            finish();
            return;
        }
        nonce = n;
        uid = u;
        packageName = p == null ? "" : p;

        ImageView iconView = findViewById(R.id.appIcon);
        TextView appNameView = findViewById(R.id.appName);
        TextView packageView = findViewById(R.id.packageName);
        durationSpinner = findViewById(R.id.durationSpinner);
        denyButton = findViewById(R.id.denyButton);
        grantButton = findViewById(R.id.grantButton);

        PackageManager pm = getPackageManager();
        String label = null;
        Drawable icon = null;
        if (PACKAGE_PATTERN.matcher(packageName).matches()) {
            try {
                ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
                if (info.uid == uid) {
                    label = info.loadLabel(pm).toString();
                    icon = info.loadIcon(pm);
                }
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        if (label == null || label.trim().isEmpty()) {
            label = "UID " + uid;
            icon = pm.getDefaultActivityIcon();
        }
        appNameView.setText(label);
        packageView.setText(packageName.startsWith("uid:") ? "uid " + uid : packageName);
        iconView.setImageDrawable(icon);

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item,
                getResources().getStringArray(R.array.superuser_duration_options));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        durationSpinner.setAdapter(adapter);
        durationSpinner.setSelection(0);

        denyButton.setOnClickListener(v -> decide("DENY"));
        grantButton.setOnClickListener(v -> {
            int pos = durationSpinner.getSelectedItemPosition();
            long seconds = pos >= 0 && pos < DURATION_SECONDS.length ? DURATION_SECONDS[pos] : 0L;
            decide("ALLOW " + seconds);
        });

        ui.postDelayed(timeout, REQUEST_TIMEOUT_MS);
    }

    @Override
    public void onBackPressed() {
        if (!decided) {
            decide("DENY");
        } else {
            finish();
        }
    }

    private void decide(String response) {
        if (decided) {
            return;
        }
        decided = true;
        ui.removeCallbacks(timeout);
        denyButton.setEnabled(false);
        grantButton.setEnabled(false);
        durationSpinner.setEnabled(false);
        boolean ok = writeResponse(response);
        if (!ok) {
            Toast.makeText(this, R.string.superuser_request_failed, Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    private boolean writeResponse(String response) {
        try {
            File respDir = new File(STORE_DIR, "resp");
            if (!respDir.isDirectory() && !respDir.mkdirs()) {
                return false;
            }
            File tmp = new File(respDir, "." + nonce + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp, false)) {
                out.write((response + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            File dst = new File(respDir, nonce);
            if (dst.exists()) {
                dst.delete();
            }
            return tmp.renameTo(dst);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(timeout);
        super.onDestroy();
    }
}
