package com.baldeep.pixelwidgets

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock

/** What a tap on a widget can do. */
object Tap {
    const val ALARMS = "alarms"
    const val REFRESH = "refresh"
    const val HEALTH = "health"
    const val SETTINGS = "settings"
    const val BATTERY = "battery"

    fun label(ctx: Context, tap: String): String = when (tap) {
        ALARMS -> "Alarms"
        REFRESH -> "Refresh now"
        HEALTH -> "Google Health"
        SETTINGS -> "Pixel Widgets settings"
        BATTERY -> "Battery settings"
        else -> try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(tap, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            "App not installed"
        }
    }

    /** Name and package of every app that can be opened. */
    fun apps(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }

    fun intent(ctx: Context, tap: String): PendingIntent {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        if (tap == REFRESH) return PendingIntent.getBroadcast(ctx, 3, Intent(ctx, RefreshReceiver::class.java).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), flags)
        val open = when (tap) {
            ALARMS -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            SETTINGS -> null
            BATTERY -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
            HEALTH -> ctx.packageManager.getLaunchIntentForPackage(Health.GOOGLE_HEALTH)
            else -> ctx.packageManager.getLaunchIntentForPackage(tap)
        }
            // A widget asks for the app when something has to be set right, which is done in its settings
            ?: Intent(ctx, MainActivity::class.java).putExtra(MainActivity.TAB, Page.SETTINGS.name)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(ctx, 2, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
    }
}
