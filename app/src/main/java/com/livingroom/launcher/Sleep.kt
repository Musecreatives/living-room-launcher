package com.livingroom.launcher

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent

/** Sleep timer lengths in minutes, in the order OK steps through them; 0 is off. */
val SLEEP_STEPS = listOf(0, 15, 30, 60, 90, 120)

/** The step after the one the running timer was closest to. */
fun nextSleepStep(minutesLeft: Int): Int {
    // Pressing again soon after setting 30 still counts as "at 30", so it moves on to 60
    val current = SLEEP_STEPS.indexOfFirst { it >= minutesLeft }.coerceAtLeast(0)
    return SLEEP_STEPS[(current + 1) % SLEEP_STEPS.size]
}

fun setSleepTimer(
    context: Context,
    minutes: Int,
) {
    val alarms = context.getSystemService(AlarmManager::class.java)
    val pending =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, SleepReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    alarms.cancel(pending)
    val at = if (minutes == 0) 0L else System.currentTimeMillis() + minutes * 60_000L
    if (at > 0) alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, pending)
    HomePrefs(context).sleepAt = at
}

/** Pauses whatever is playing. The box's own screensaver and sleep settings take over from there. */
class SleepReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent?,
    ) {
        HomePrefs(context).sleepAt = 0L
        val audio = context.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
    }
}
