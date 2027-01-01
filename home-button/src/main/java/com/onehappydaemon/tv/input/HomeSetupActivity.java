package com.onehappydaemon.tv.input;

import android.app.Activity;
import android.os.Bundle;

public final class HomeSetupActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getIntent().hasExtra("restore_adb")) {
            HomeBootReceiver.setAdbRecovery(this, getIntent().getBooleanExtra("restore_adb", false));
        }
        // An explicit launch also clears Android's stopped state after a fresh install.
        HomeBootReceiver.restoreService(this);
        finish();
    }
}
