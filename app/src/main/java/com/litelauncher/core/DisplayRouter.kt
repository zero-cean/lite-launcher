package com.litelauncher.core

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.hardware.display.DisplayManager
import android.view.Display

class DisplayRouter {

    enum class LaunchResult {
        LAUNCHED,
        FALLBACK_CURRENT_DISPLAY,
        APP_NOT_FOUND
    }

    fun resolveAlternateDisplayId(currentDisplayId: Int, availableDisplayIds: List<Int>): Int? {
        val others = availableDisplayIds.filter { it != currentDisplayId }
        if (others.isEmpty()) return null
        // On AYN Thor, Display.DEFAULT_DISPLAY (0) is the 6.0" Top Screen
        return if (currentDisplayId != Display.DEFAULT_DISPLAY && Display.DEFAULT_DISPLAY in others) {
            Display.DEFAULT_DISPLAY
        } else {
            others.first()
        }
    }

    fun getAvailableDisplayIds(activity: Activity): List<Int> {
        val dm = activity.getSystemService(DisplayManager::class.java) ?: return listOf(Display.DEFAULT_DISPLAY)
        return dm.displays.map { it.displayId }
    }

    fun getCurrentDisplayId(activity: Activity): Int =
        activity.display?.displayId ?: Display.DEFAULT_DISPLAY

    fun hasAlternateDisplay(activity: Activity): Boolean {
        val current = getCurrentDisplayId(activity)
        return resolveAlternateDisplayId(current, getAvailableDisplayIds(activity)) != null
    }

    fun isLauncherOnDefaultDisplay(activity: Activity): Boolean =
        getCurrentDisplayId(activity) == Display.DEFAULT_DISPLAY

    fun launchOnCurrentDisplay(activity: Activity, packageName: String): LaunchResult {
        val intent = buildLaunchIntent(activity, packageName) ?: return LaunchResult.APP_NOT_FOUND
        return try {
            activity.startActivity(intent)
            LaunchResult.LAUNCHED
        } catch (_: Exception) {
            LaunchResult.APP_NOT_FOUND
        }
    }

    fun launchOnAlternateDisplay(activity: Activity, packageName: String): LaunchResult {
        val intent = buildLaunchIntent(activity, packageName) ?: return LaunchResult.APP_NOT_FOUND
        val currentId = getCurrentDisplayId(activity)
        val targetId = resolveAlternateDisplayId(currentId, getAvailableDisplayIds(activity))
            ?: return run {
                activity.startActivity(intent)
                LaunchResult.FALLBACK_CURRENT_DISPLAY
            }
        return try {
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(targetId).toBundle()
            activity.startActivity(intent, options)
            LaunchResult.LAUNCHED
        } catch (_: Exception) {
            try {
                activity.startActivity(intent)
                LaunchResult.FALLBACK_CURRENT_DISPLAY
            } catch (_: Exception) {
                LaunchResult.APP_NOT_FOUND
            }
        }
    }

    private fun buildLaunchIntent(activity: Activity, packageName: String): Intent? {
        val intent = activity.packageManager.getLaunchIntentForPackage(packageName) ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return intent
    }
}
