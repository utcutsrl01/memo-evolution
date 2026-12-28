package com.utcut.memoevolution

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps the list of reminders the web page sends, and asks AlarmManager to fire each one.
 * The list is saved in SharedPreferences so that BootReceiver can set the alarms again
 * after a restart or an app update.
 */
object Reminders {
    const val CHANNEL = "reminders"
    private const val PREFS = "reminders"
    private const val KEY = "list"

    data class Reminder(val id: String, val at: Long, val title: String, val body: String)

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            ch.description = context.getString(R.string.channel_desc)
            nm.createNotificationChannel(ch)
        }
    }

    /** Replaces every scheduled reminder with the ones in [json]: [{id, at, title, body}]. */
    fun replaceAll(context: Context, json: String) {
        val old = load(context)
        old.forEach { cancel(context, it.id) }
        val now = System.currentTimeMillis()
        val list = parse(json).filter { it.at > now }
        save(context, list)
        list.forEach { schedule(context, it) }
    }

    /** Sets the saved alarms again (after a reboot, an update or a permission change). */
    fun restore(context: Context) {
        val now = System.currentTimeMillis()
        val list = load(context).filter { it.at > now }
        save(context, list)
        list.forEach { schedule(context, it) }
    }

    fun canExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: false
    }

    private fun pending(context: Context, r: Reminder?, id: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.utcut.memoevolution.REMIND.$id"
            putExtra("id", id)
            if (r != null) {
                putExtra("title", r.title)
                putExtra("body", r.body)
            }
        }
        return PendingIntent.getBroadcast(
            context, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedule(context: Context, r: Reminder) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, r, r.id)
        try {
            if (canExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
            } else {
                // Without the "Alarms & reminders" permission Android may deliver it a few minutes late.
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.at, pi)
        }
    }

    private fun cancel(context: Context, id: String) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context, null, id))
    }

    fun forget(context: Context, id: String) {
        save(context, load(context).filter { it.id != id })
    }

    private fun parse(json: String): List<Reminder> {
        val out = mutableListOf<Reminder>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += Reminder(
                    o.getString("id"),
                    o.getLong("at"),
                    o.optString("title", "Promemoria").take(200),
                    o.optString("body", "").take(300)
                )
            }
        } catch (_: Exception) {
        }
        return out.take(400)
    }

    private fun load(context: Context): List<Reminder> =
        parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]")

    private fun save(context: Context, list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("at", it.at).put("title", it.title).put("body", it.body))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
