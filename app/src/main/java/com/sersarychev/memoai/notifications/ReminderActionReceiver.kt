package com.sersarychev.memoai.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.sersarychev.memoai.data.Repository

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1L)
        if (id <= 0L) return
        val repo = Repository(context)
        when (intent.action) {
            ACTION_DONE -> {
                repo.setReminderDone(id, true)
                NotificationManagerCompat.from(context).cancel(id.toInt())
            }

            ACTION_SNOOZE -> {
                val reminder = repo.reminder(id) ?: return
                val newAt = System.currentTimeMillis() + SNOOZE_MILLIS
                repo.updateReminderTrigger(id, newAt)
                ReminderScheduler.schedule(context, reminder.copy(triggerAt = newAt))
                NotificationManagerCompat.from(context).cancel(id.toInt())
            }
        }
    }

    companion object {
        const val ACTION_DONE = "com.sersarychev.memoai.REMINDER_DONE"
        const val ACTION_SNOOZE = "com.sersarychev.memoai.REMINDER_SNOOZE"
        private const val SNOOZE_MILLIS = 10 * 60 * 1000L
    }
}
