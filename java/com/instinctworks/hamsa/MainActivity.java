package com.instinctworks.hamsa;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private EditText keyInput;
    private EditText tryInput;
    private TextView keyStatus;
    private TextView overlayStatus;
    private TextView accStatus;
    private TextView tryResult;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        keyInput = findViewById(R.id.key_input);
        tryInput = findViewById(R.id.try_input);
        keyStatus = findViewById(R.id.key_status);
        overlayStatus = findViewById(R.id.overlay_status);
        accStatus = findViewById(R.id.acc_status);
        tryResult = findViewById(R.id.try_result);

        String saved = KeyVault.load(this);
        if (saved != null && !saved.isEmpty()) {
            keyInput.setText(saved);
            keyStatus.setText(R.string.key_saved);
        }

        findViewById(R.id.btn_save_key).setOnClickListener(v -> saveKey());
        findViewById(R.id.btn_new_key).setOnClickListener(v -> {
            keyInput.setText(HamsaCrypto.randomKeyString());
            keyStatus.setText(R.string.key_generated);
        });
        findViewById(R.id.btn_overlay).setOnClickListener(v -> askOverlay());
        findViewById(R.id.btn_acc).setOnClickListener(v -> askAccessibility());
        findViewById(R.id.btn_start).setOnClickListener(v -> startHamsa());
        findViewById(R.id.btn_try_enc).setOnClickListener(v -> tryEncrypt());
        findViewById(R.id.btn_try_dec).setOnClickListener(v -> tryDecrypt());

        askNotifications();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStates();
    }

    private void refreshStates() {
        boolean overlay = Settings.canDrawOverlays(this);
        overlayStatus.setText(overlay ? R.string.perm_on : R.string.perm_off);
        overlayStatus.setTextColor(getColor(overlay ? R.color.mint_deep : R.color.muted));
        boolean acc = accessibilityEnabled();
        accStatus.setText(acc ? R.string.perm_on : R.string.perm_off);
        accStatus.setTextColor(getColor(acc ? R.color.mint_deep : R.color.muted));
    }

    private boolean accessibilityEnabled() {
        if (HamsaAccessibilityService.isRunning()) return true;
        try {
            String enabled = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            String me = getPackageName() + "/" + HamsaAccessibilityService.class.getName();
            String meShort = getPackageName() + "/." + HamsaAccessibilityService.class.getSimpleName();
            return enabled.contains(me) || enabled.contains(meShort);
        } catch (Throwable t) {
            return false;
        }
    }

    private void saveKey() {
        String k = HamsaCrypto.normalizeKey(keyInput.getText().toString());
        if (k.isEmpty()) {
            keyStatus.setText(R.string.key_empty);
            return;
        }
        KeyVault.save(this, k);
        keyInput.setText(k);
        keyStatus.setText(R.string.key_saved);
        toast(getString(R.string.key_saved));
    }

    private void askOverlay() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    private void askAccessibility() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Throwable ignored) {
        }
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 11);
            } catch (Throwable ignored) {
            }
        }
    }

    private void startHamsa() {
        if (!Settings.canDrawOverlays(this)) {
            toast(getString(R.string.start_no_overlay));
            askOverlay();
            return;
        }
        String k = KeyVault.load(this);
        if (k == null || k.isEmpty()) {
            toast(getString(R.string.status_no_key));
            return;
        }
        OverlayService.start(this);
        toast(getString(R.string.start_done));
        moveTaskToBack(true);
    }

    private void tryEncrypt() {
        String k = KeyVault.load(this);
        if (k == null || k.isEmpty()) {
            tryResult.setText(R.string.status_no_key);
            return;
        }
        String plain = tryInput.getText().toString().trim();
        if (plain.isEmpty()) {
            tryResult.setText(R.string.status_nothing);
            return;
        }
        try {
            tryResult.setText(HamsaCrypto.encrypt(plain, k));
        } catch (Throwable t) {
            tryResult.setText(R.string.status_crypto_fail);
        }
    }

    private void tryDecrypt() {
        String k = KeyVault.load(this);
        if (k == null || k.isEmpty()) {
            tryResult.setText(R.string.status_no_key);
            return;
        }
        String wire = tryInput.getText().toString().trim();
        if (wire.isEmpty()) {
            tryResult.setText(R.string.status_paste_first);
            return;
        }
        try {
            tryResult.setText(HamsaCrypto.decrypt(wire, k));
        } catch (Throwable t) {
            tryResult.setText(R.string.status_wrong_key);
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
