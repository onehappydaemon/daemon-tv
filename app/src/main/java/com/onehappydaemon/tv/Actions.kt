package com.onehappydaemon.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

object Actions {
    private const val XiaomiSettings = "com.xiaomi.mitv.settings"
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

    fun openAppInfo(context: Context, pkg: String) {
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
        if (startSettings(
                context,
                Intent(details).setClassName(AndroidTvSettings, "$AndroidTvSettings.device.apps.AppManagementActivity"),
                details,
            )
        ) return

        if (startSettings(
                context,
                Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_SETTINGS),
                xiaomiSettings(),
                Intent(Settings.ACTION_SETTINGS),
            )
        ) {
            toast(context, context.getString(R.string.toast_choose_app_in_settings))
        } else {
            toast(context, context.getString(R.string.toast_app_info_unavailable))
        }
    }

    fun uninstall(context: Context, pkg: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        }
    }

    fun openTvSettings(context: Context) {
        startSettings(context, xiaomiSettings(), Intent(Settings.ACTION_SETTINGS))
    }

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
        if (!startSettings(context, *intents.toTypedArray())) {
            toast(context, context.getString(R.string.toast_network_settings_unavailable))
        }
    }

    fun openVpnSettings(context: Context) {
        runCatching { context.startActivity(Intent("android.settings.VPN_SETTINGS")) }
            .onFailure { openSystemSettings(context) }
    }

    private fun startSettings(context: Context, vararg intents: Intent): Boolean =
        intents.any { runCatching { context.startActivity(it) }.isSuccess }
}
