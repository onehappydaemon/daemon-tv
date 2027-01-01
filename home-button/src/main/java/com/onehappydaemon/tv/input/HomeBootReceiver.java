package com.onehappydaemon.tv.input;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

public final class HomeBootReceiver extends BroadcastReceiver {
    private static final long RESTORE_RETRY_DELAY_MS = 3_000;
    private static final long BOOT_SETTLE_DELAY_MS = 7_000;
    private static final long HOME_START_WINDOW_MS = 180_000;
    private static final long XIAOMI_STARTUP_WINDOW_MS = 25_000;
    private static final long XIAOMI_HANDOFF_DELAY_MS = 4_500;
    private static final String HOME_PREFS = "home_start";
    private static final String RESTORE_ADB = "restore_adb";
    private static boolean launchPending;
    private static boolean homeServiceConnected;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) || !canRestore(context)) return;
        Context app = context.getApplicationContext();
        launchPending = SystemClock.elapsedRealtime() < HOME_START_WINDOW_MS;
        restoreBootSettings(app);
        launchWhenReady(app);

        PendingResult pending = goAsync();
        Handler handler = new Handler(Looper.getMainLooper());
        // Redmi can write its default accessibility list while boot is still settling.
        handler.postDelayed(() -> {
            restoreBootSettings(app);
            launchWhenReady(app);
        }, RESTORE_RETRY_DELAY_MS);
        handler.postDelayed(() -> {
            try {
                restoreBootSettings(app);
                launchWhenReady(app);
            } finally {
                launchPending = false;
                pending.finish();
            }
        }, BOOT_SETTLE_DELAY_MS);
    }

    static void updateServiceConnection(Context context, boolean connected) {
        homeServiceConnected = connected;
        if (!connected) return;
        if (launchPending) {
            launchWhenReady(context);
        } else {
            launchEarlyOncePerBoot(context);
        }
    }

    private static void launchEarlyOncePerBoot(Context context) {
        if (Build.VERSION.SDK_INT < 24 || !canRestore(context)
                || SystemClock.elapsedRealtime() >= HOME_START_WINDOW_MS) return;
        UserManager user = (UserManager) context.getSystemService(Context.USER_SERVICE);
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (user == null || !user.isUserUnlocked() || power == null || !power.isInteractive()) return;
        int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        if (boot < 0) return;
        SharedPreferences prefs = context.getSharedPreferences(HOME_PREFS, Context.MODE_PRIVATE);
        if (prefs.getInt("early_boot", -1) != boot && HomeButtonService.openLauncher(context)) {
            prefs.edit().putInt("early_boot", boot).apply();
            // Redmi brings its own Home to the front again as the display starts.
            if (SystemClock.elapsedRealtime() < XIAOMI_STARTUP_WINDOW_MS) {
                Context app = context.getApplicationContext();
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (homeServiceConnected && power.isInteractive()) HomeButtonService.openLauncher(app);
                }, XIAOMI_HANDOFF_DELAY_MS);
            }
        }
    }

    static void setAdbRecovery(Context context, boolean enabled) {
        context.getSharedPreferences(HOME_PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(RESTORE_ADB, enabled).apply();
    }

    private static void restoreBootSettings(Context context) {
        restoreService(context);
        if (!context.getSharedPreferences(HOME_PREFS, Context.MODE_PRIVATE)
                .getBoolean(RESTORE_ADB, false)) return;

        ContentResolver settings = context.getContentResolver();
        try {
            if (Settings.Global.getInt(settings, Settings.Global.ADB_ENABLED, 0) == 0) {
                boolean restored = Settings.Global.putInt(settings, Settings.Global.ADB_ENABLED, 1);
                Log.i("DaemonTvHome", "ADB boot restore: " + restored);
            }
        } catch (SecurityException denied) {
            Log.w("DaemonTvHome", "ADB boot restore denied", denied);
        }
    }

    private static void launchWhenReady(Context context) {
        if (!launchPending || !homeServiceConnected) return;
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        if (power != null && power.isInteractive() && HomeButtonService.openLauncher(context)) {
            launchPending = false;
        }
    }

    static boolean restoreService(Context context) {
        if (!canRestore(context)) return false;
        ContentResolver settings = context.getContentResolver();
        ComponentName service = new ComponentName(context, HomeButtonService.class);
        try {
            String enabled = Settings.Secure.getString(settings, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            boolean present = false;
            if (!TextUtils.isEmpty(enabled)) {
                for (String entry : enabled.split(":")) {
                    if (service.equals(ComponentName.unflattenFromString(entry))) {
                        present = true;
                        break;
                    }
                }
            }
            if (!present) {
                String updated = TextUtils.isEmpty(enabled)
                        ? service.flattenToString()
                        : enabled + ":" + service.flattenToString();
                if (!Settings.Secure.putString(settings, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated)) {
                    return false;
                }
            }
            return Settings.Secure.getInt(settings, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
                    || Settings.Secure.putInt(settings, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        } catch (SecurityException denied) {
            return false;
        }
    }

    private static boolean canRestore(Context context) {
        return context.checkCallingOrSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }
}
