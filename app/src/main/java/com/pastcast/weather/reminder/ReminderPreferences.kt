package com.pastcast.weather.reminder

import android.content.Context

object ReminderPreferences {
    private const val PREFS_NAME = "farmercast-reminders"
    private const val DAILY_REMINDER = "daily_weather_reminder"
    private const val DAILY_REMINDER_HOUR = "daily_weather_reminder_hour"

    fun isDailyReminderEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(DAILY_REMINDER, false)
    }

    fun setDailyReminderEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(DAILY_REMINDER, enabled)
            .apply()
    }

    fun dailyReminderHour(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(DAILY_REMINDER_HOUR, 7)
            .coerceIn(0, 23)
    }

    fun setDailyReminderHour(context: Context, hour: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(DAILY_REMINDER_HOUR, hour.coerceIn(0, 23))
            .apply()
    }
}
