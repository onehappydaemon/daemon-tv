package com.onehappydaemon.tv.input;

import android.app.Activity;
import android.os.Bundle;

public final class HomeSetupActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // An explicit launch also clears Android's stopped state after a fresh install.
        HomeBootReceiver.restoreService(this);
        finish();
    }
}
