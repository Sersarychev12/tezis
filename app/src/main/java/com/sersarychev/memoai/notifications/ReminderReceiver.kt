package com.sersarychev.memoai.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", 0L)
        val text = intent.getStringExtra("text").orEmpty().ifBlank { "Напоминание" }
        NotificationHelper.showReminder(context, id, text)
    }
}
