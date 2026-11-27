package com.inssaprova.app

import android.app.*
import android.content.*
import android.os.Build
import java.time.ZonedDateTime

internal object StudyReminder {
    fun prefs(context: Context) = context.getSharedPreferences("study_reminders", Context.MODE_PRIVATE)
    private fun pending(context: Context) = PendingIntent.getBroadcast(context, 71,
        Intent(context, StudyReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java)
        manager.cancel(pending(context))
        val p = prefs(context)
        if (!p.getBoolean("enabled", false)) return
        val now = ZonedDateTime.now()
        val days = p.getInt("days", 127)
        val next = (0L..7L).map { now.plusDays(it).withHour(p.getInt("hour", 19)).withMinute(p.getInt("minute", 0)).withSecond(0).withNano(0) }
            .firstOrNull { it.isAfter(now) && days and (1 shl (it.dayOfWeek.value - 1)) != 0 } ?: return
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pending(context))
    }
}

class StudyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != null) { StudyReminder.schedule(context); return }
        if (!StudyReminder.prefs(context).getBoolean("enabled", false)) return
        StudyReminder.schedule(context)
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("study_reminder", "Lembretes de estudo", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 72, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(72, Notification.Builder(context, "study_reminder")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Hora de estudar")
            .setContentText("Abra o INSSAprova e avance na sua meta de estudo.")
            .setContentIntent(open).setAutoCancel(true).build())
    }
}
