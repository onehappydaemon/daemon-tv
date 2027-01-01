package com.onehappydaemon.tv.input;

import android.accessibilityservice.AccessibilityService;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PatternMatcher;
import android.os.PowerManager;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public final class HomeButtonService extends AccessibilityService {
    private static final String LAUNCHER_PACKAGE = "com.onehappydaemon.tv";
    private static final ComponentName LAUNCHER =
            new ComponentName(LAUNCHER_PACKAGE, LAUNCHER_PACKAGE + ".MainActivity");
    private static final long RESTORE_DELAY_MS = 1_250;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable restoreLauncher = this::restoreIfStopped;
    private boolean receiverRegistered;
    private boolean handlingHome;

    private final BroadcastReceiver packageRestarted = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_PACKAGE_RESTARTED.equals(intent.getAction()) ||
                    intent.getData() == null ||
                    !LAUNCHER_PACKAGE.equals(intent.getData().getSchemeSpecificPart())) return;

            // Xiaomi removes the task and force-stops the launcher in the same operation.
            handler.removeCallbacks(restoreLauncher);
            handler.postDelayed(restoreLauncher, RESTORE_DELAY_MS);
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        HomeBootReceiver.updateServiceConnection(this, true);
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_RESTARTED);
        filter.addDataScheme("package");
        filter.addDataSchemeSpecificPart(LAUNCHER_PACKAGE, PatternMatcher.PATTERN_LITERAL);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(packageRestarted, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(packageRestarted, filter);
        }
        receiverRegistered = true;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        stopMonitoring();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        stopMonitoring();
        super.onDestroy();
    }

    private void stopMonitoring() {
        HomeBootReceiver.updateServiceConnection(this, false);
        if (receiverRegistered) {
            unregisterReceiver(packageRestarted);
            receiverRegistered = false;
        }
        handler.removeCallbacks(restoreLauncher);
        handlingHome = false;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {
        handlingHome = false;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            handlingHome = getPackageManager().resolveActivity(homeIntent(), 0) != null;
        }
        if (!handlingHome) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) {
            handlingHome = false;
            if (!event.isCanceled()) {
                handler.removeCallbacks(restoreLauncher);
                if (!openLauncher()) performGlobalAction(GLOBAL_ACTION_HOME);
            }
        }
        return true;
    }

    private void restoreIfStopped() {
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager == null || !powerManager.isInteractive()) return;
        try {
            ApplicationInfo launcher = getPackageManager().getApplicationInfo(LAUNCHER_PACKAGE, 0);
            if (launcher.enabled && (launcher.flags & ApplicationInfo.FLAG_STOPPED) != 0) {
                openLauncher();
            }
        } catch (PackageManager.NameNotFoundException ignored) {
            // The launcher was uninstalled.
        }
    }

    private boolean openLauncher() {
        return openLauncher(this);
    }

    static boolean openLauncher(Context context) {
        try {
            context.startActivity(homeIntent());
            return true;
        } catch (ActivityNotFoundException ignored) {
            return false;
        }
    }

    private static Intent homeIntent() {
        return new Intent(Intent.ACTION_MAIN)
                .setComponent(LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }
}
