package com.example.sprach_tagebuch

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.sprach_tagebuch.text.nextReminder
import java.time.ZonedDateTime

/** Tägliche Erinnerung. Android darf sie um einige Minuten verschieben, um Akku zu sparen. */
object Reminder {
    const val ACTION = "com.example.sprach_tagebuch.REMIND"
    private const val CHANNEL = "reminder"
    private const val ID = 1

    fun schedule(app: DiaryApp) {
        val alarms = app.getSystemService(AlarmManager::class.java)
        val alarm = PendingIntent.getBroadcast(
            app,
            0,
            Intent(app, ReminderReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (app.settings.reminderOn) {
            val next = nextReminder(ZonedDateTime.now(), app.settings.reminderMinutes)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), alarm)
        } else {
            alarms.cancel(alarm)
        }
    }

    fun show(app: DiaryApp) {
        val texts = app.settings.localized(app)
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, texts.getString(R.string.reminder), NotificationManager.IMPORTANCE_DEFAULT),
        )
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            app,
            0,
            Intent(app, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_edit)
            .setContentTitle(texts.getString(R.string.reminder_title))
            .setContentText(texts.getString(R.string.reminder_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(ID, notification)
    }
}

/** Zeigt die Erinnerung und plant die nächste, auch nach Neustart, Update oder Zeitumstellung. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as DiaryApp
        if (intent.action == Reminder.ACTION && app.settings.reminderOn) Reminder.show(app)
        Reminder.schedule(app)
    }
}
