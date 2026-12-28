package com.utcut.memoevolution

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Alarms are wiped by a reboot or an update: set them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.restore(context)
    }
}
