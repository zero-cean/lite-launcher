package com.litelauncher.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import com.litelauncher.model.AppEntry
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class AppRepository(private val context: Context) {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var packageReceiver: BroadcastReceiver? = null

    fun loadAppsAsync(onLoaded: (List<AppEntry>) -> Unit) {
        executor.execute {
            val apps = queryLaunchableApps()
            mainHandler.post { onLoaded(apps) }
        }
    }

    fun registerPackageChanges(onChanged: () -> Unit) {
        if (packageReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                onChanged()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        packageReceiver = receiver
    }

    fun unregisterPackageChanges() {
        packageReceiver?.let {
            runCatching { context.unregisterReceiver(it) }
            packageReceiver = null
        }
    }

    fun shutdown() {
        unregisterPackageChanges()
        executor.shutdownNow()
    }

    private fun queryLaunchableApps(): List<AppEntry> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = pm.queryIntentActivities(
            launcherIntent,
            PackageManager.ResolveInfoFlags.of(0)
        )
        val seen = HashSet<String>()
        val result = ArrayList<AppEntry>(resolved.size)
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == selfPkg || !seen.add(pkg)) continue
            val act = ri.activityInfo.name ?: continue
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            val appInfo = ri.activityInfo.applicationInfo
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            result.add(
                AppEntry(
                    packageName = pkg,
                    activityName = act,
                    label = label,
                    isSystemApp = isSystem
                )
            )
        }
        result.sortBy { it.label.lowercase() }
        return result
    }
}
