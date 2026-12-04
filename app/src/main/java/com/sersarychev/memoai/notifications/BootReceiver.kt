package com.sersarychev.memoai.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sersarychev.memoai.data.ProviderStore
import com.sersarychev.memoai.data.Repository

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val repo = Repository(context)
        repo.pendingReminders().forEach { ReminderScheduler.schedule(context, it) }
        val store = ProviderStore(context)
        DigestScheduler.schedule(context, store.digestHour(), store.digestMinute())
    }
}
