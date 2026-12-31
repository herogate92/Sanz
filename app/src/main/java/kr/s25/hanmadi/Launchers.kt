package kr.s25.hanmadi

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import java.text.Collator
import java.util.Locale

object Launchers {
    @Suppress("DEPRECATION")
    private fun entries(c: Context, pkg: String? = null): List<LauncherApp> {
        // Use the same resource context for catalog scans, approval and retries.
        val pm = c.applicationContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        return pm.queryIntentActivities(intent, 0).mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            if (!activity.exported || activity.packageName == c.packageName ||
                activity.permission?.let { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED } == true)
                return@mapNotNull null
            val title = runCatching { info.loadLabel(pm).toString() }.getOrNull()
                ?.filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
                ?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val app = activity.applicationInfo
            val label = when {
                info.nonLocalizedLabel != null || (info.resolvePackageName != null &&
                    info.resolvePackageName != activity.packageName) -> 0
                info.labelRes != 0 -> info.labelRes
                activity.nonLocalizedLabel != null -> 0
                activity.labelRes != 0 -> activity.labelRes
                app.nonLocalizedLabel != null -> 0
                else -> app.labelRes
            }
            LauncherApp(title, activity.packageName, activity.name,
                LauncherApp.LabelSource(app.uid,app.sourceDir.orEmpty(),label))
        }
    }

    fun catalog(c: Context): AppCatalog {
        val collator = Collator.getInstance(Locale.KOREAN)
        return AppCatalog(entries(c).sortedWith(compareBy(collator) { it.title }))
    }

    fun calculator(c: Context): Intent {
        if (c.getSharedPreferences("options",Context.MODE_PRIVATE).getBoolean("pad", false))
            return Intent(c,PadActivity::class.java)
        val external = Routes.calculator.firstNotNullOfOrNull { pkg ->
            c.packageManager.getLaunchIntentForPackage(pkg)?.takeIf { it.component?.packageName==pkg }
        }
        return external ?: Intent(c,PadActivity::class.java)
    }

    fun intent(c: Context, dest: OpenTarget): Intent? {
        if (dest is LauncherApp) {
            // Re-query export and permission checks even if the catalog is still warm.
            if (entries(c,dest.pkg).none(dest::matchesForLaunch)) return null
            return Intent.makeMainActivity(ComponentName(dest.pkg, dest.activity))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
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
