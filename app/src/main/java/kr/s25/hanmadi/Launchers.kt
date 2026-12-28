package kr.s25.hanmadi

import android.content.Context
import android.content.Intent
import android.provider.Settings

object Launchers {
    fun calculator(c: Context): Intent {
        if (c.getSharedPreferences("options",Context.MODE_PRIVATE).getBoolean("pad", false))
            return Intent(c,PadActivity::class.java)
        val external = Routes.calculator.firstNotNullOfOrNull { pkg ->
            c.packageManager.getLaunchIntentForPackage(pkg)?.takeIf { it.component?.packageName==pkg }
        }
        return external ?: Intent(c,PadActivity::class.java)
    }

    fun intent(c: Context, dest: Destination): Intent? {
        if(dest==Destination.CALCULATOR) return calculator(c)
        val settings = when (dest) {
            Destination.WIFI -> Settings.ACTION_WIFI_SETTINGS
            Destination.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            Destination.SOUND -> Settings.ACTION_SOUND_SETTINGS
            Destination.STORAGE -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            Destination.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            Destination.BATTERY -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            Destination.DATE -> Settings.ACTION_DATE_SETTINGS
            else -> null
        }
        val pm = c.packageManager
        val intent = if (settings != null) Intent(settings).setPackage(Routes.SETTINGS)
            else dest.apps.firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) } ?: return null
        val actual = intent.resolveActivity(pm) ?: return null
        return if (actual.packageName in dest.apps) intent.setComponent(actual) else null
    }
}
