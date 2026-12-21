package dev.netpilot.service.ScheduleEngine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dev.netpilot.core.model.*
import dev.netpilot.core.schedule.ScheduleCalculator
import dev.netpilot.receiver.ScheduleAlarmReceiver
import java.time.Instant
import java.time.ZoneId

/** Public SDK fallback. The independent root engine also owns its own system alarm. */
class AppScheduleEngine(private val context: Context) {
    private val alarm = context.getSystemService(AlarmManager::class.java)
    private val pending = PendingIntent.getBroadcast(context, 91, Intent(context, ScheduleAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private val preferences = context.createDeviceProtectedStorageContext().getSharedPreferences("schedule-alarm", Context.MODE_PRIVATE)
    fun mode(): AlarmMode {
        val saved = preferences.getString("mode", null)
        return AlarmMode.entries.firstOrNull { it.name == saved } ?: AlarmMode.UNKNOWN
    }
    private fun record(mode: AlarmMode): AlarmMode {
        if (mode != this.mode()) preferences.edit().putString("mode", mode.name).apply()
        return mode
    }
    fun cancel() { alarm.cancel(pending); record(AlarmMode.UNKNOWN) }
    fun reschedule(config: AppConfig, schedule: ScheduleDocument): AlarmMode {
        alarm.cancel(pending)
        if (!config.guardian.installed || config.guardian.paused || config.wifiMode != WifiMode.AUTO) return record(AlarmMode.UNKNOWN)
        val next = ScheduleCalculator.evaluate(schedule.slots, Instant.now(), ZoneId.systemDefault()).next ?: return record(AlarmMode.UNKNOWN)
        if (Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()) {
            try {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.instant.toEpochMilli(), pending)
                return record(AlarmMode.APP_EXACT)
            } catch (_: Exception) { /* Retry without exact-alarm permission. */ }
        }
        return record(try {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.instant.toEpochMilli(), pending)
            AlarmMode.INEXACT
        } catch (_: Exception) { AlarmMode.TIMER_ONLY })
    }
}
