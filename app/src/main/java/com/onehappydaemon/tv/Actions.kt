package com.onehappydaemon.tv

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat

object Actions {
    private const val XiaomiSettings = "com.xiaomi.mitv.settings"
    private const val XiaomiTvManager = "com.xiaomi.mitv.tvmanager"
    private const val XiaomiSystemUi = "com.xiaomi.mitv.systemui"
    private const val XiaomiSystemUiPermission = "$XiaomiSystemUi.MiTVSystemUIService.SEND_COMMAND"
    private const val XiaomiRecentsCommand = 9
    private const val AndroidTvSettings = "com.android.tv.settings"

    fun toast(context: Context, msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun launchApp(context: Context, pkg: String) {
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
            ?: pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            runCatching { context.startActivity(intent) }
                .onFailure { toast(context, context.getString(R.string.toast_cannot_open)) }
        } else toast(context, context.getString(R.string.toast_no_launchable))
    }

    fun uninstall(context: Context, pkg: String) {
        val pm = context.packageManager
        val app = try {
            pm.getApplicationInfo(pkg, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            toast(context, context.getString(R.string.toast_uninstall_unavailable))
            return
        }
        val isSystemApp = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        if (isSystemApp && pm.resolveActivity(xiaomiSettings(), PackageManager.MATCH_DEFAULT_ONLY) != null) {
            val manageApps = Intent("$XiaomiTvManager.action.UNINSTALL_APP").setPackage(XiaomiTvManager)
            val managerHome = pm.getLaunchIntentForPackage(XiaomiTvManager)
            if (!startFirstAvailable(context, manageApps) &&
                (managerHome == null || !startFirstAvailable(context, managerHome))
            ) {
                toast(context, context.getString(R.string.toast_uninstall_xiaomi_system_app))
            }
            return
        }
        val uri = Uri.fromParts("package", pkg, null)
        // Both intents request the system's confirmation UI. Daemon TV is not the installer of record.
        @Suppress("DEPRECATION")
        val confirm = Intent(Intent.ACTION_UNINSTALL_PACKAGE, uri)
        if (!startFirstAvailable(context, confirm, Intent(Intent.ACTION_DELETE, uri))) {
            toast(context, context.getString(R.string.toast_uninstall_unavailable))
        }
    }

    fun openTvSettings(context: Context) {
        startFirstAvailable(context, xiaomiSettings(), Intent(Settings.ACTION_SETTINGS))
    }

    fun canOpenRecents(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, XiaomiSystemUiPermission) == PackageManager.PERMISSION_GRANTED &&
            context.packageManager.resolveService(recentsIntent(), 0)?.serviceInfo?.exported == true

    fun openRecents(context: Context): Boolean {
        val opened = runCatching { context.startService(recentsIntent()) != null }.getOrDefault(false)
        if (!opened) toast(context, context.getString(R.string.toast_recents_unavailable))
        return opened
    }

    private fun recentsIntent() = Intent("com.android.systemui.STATUSBAR_CONTROL")
        .setClassName(XiaomiSystemUi, "$XiaomiSystemUi.MiTVSystemUIService")
        .putExtra("command", XiaomiRecentsCommand)

    private fun xiaomiSettings() =
        Intent("$XiaomiSettings.SETTINGS").setPackage(XiaomiSettings)

    private fun openSystemSettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    fun openNetworkSettings(context: Context) {
        val wifi = Intent("$XiaomiSettings.WIFI_SETTINGS")
        val intents = buildList {
            add(Intent(wifi).setClassName(XiaomiSettings, "$XiaomiSettings.wifi.MitvWifiActivity"))
            add(wifi.setPackage(XiaomiSettings))
            add(Intent(Settings.ACTION_WIFI_SETTINGS).setPackage(AndroidTvSettings))
            add(Intent(Settings.ACTION_WIFI_SETTINGS))
            if (Build.VERSION.SDK_INT >= 29) add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            add(xiaomiSettings())
            add(Intent(Settings.ACTION_SETTINGS))
        }
        if (!startFirstAvailable(context, *intents.toTypedArray())) {
            toast(context, context.getString(R.string.toast_network_settings_unavailable))
        }
    }

    fun openVpnSettings(context: Context) {
        runCatching { context.startActivity(Intent("android.settings.VPN_SETTINGS")) }
            .onFailure { openSystemSettings(context) }
    }

    private fun startFirstAvailable(context: Context, vararg intents: Intent): Boolean =
        intents.any { runCatching { context.startActivity(it) }.isSuccess }
}
