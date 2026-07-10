package com.pastcast.weather

import com.pastcast.weather.data.WeatherCalculations
import com.pastcast.weather.model.HourlyForecast
import com.pastcast.weather.model.HourlyWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherCalculationsTest {
    @Test
    fun calculatesDailySummaryEvents() {
        val summaries = WeatherCalculations.dailySummaries(
            listOf(
                HourlyWeather("2026-06-18T00:00", 60.0, 80.0, 0.20, 10.0, 1010.0, "test"),
                HourlyWeather("2026-06-18T12:00", 88.0, 70.0, 0.40, 33.0, 1007.0, "test")
            )
        )

        assertEquals(88.0, summaries.first().high)
        assertEquals(0.60, summaries.first().totalPrecipitation, 0.001)
        assertTrue(summaries.first().events.contains("soaking rain"))
        assertTrue(summaries.first().events.contains("strong wind"))
    }

    @Test
    fun createsTodayVsYesterdayText() {
        val daily = WeatherCalculations.dailySummaries(
            listOf(
                HourlyWeather("2026-06-18T12:00", 80.0, 50.0, 0.0, 10.0, 1010.0, "test"),
                HourlyWeather("2026-06-19T12:00", 86.0, 50.0, 0.2, 12.0, 1010.0, "test")
            )
        )

        assertTrue(WeatherCalculations.todayVsYesterday(daily).contains("warmer"))
    }

    @Test
    fun ranksFishingWindowsFromHourlyForecast() {
        val scores = WeatherCalculations.hourlyFishingScores(
            listOf(
                HourlyForecast("2026-06-21T06:00:00-04:00", null, 68, "F", "6 mph", "E", "Mostly clear", 10, 70, 1016.0),
                HourlyForecast("2026-06-21T14:00:00-04:00", null, 96, "F", "28 mph", "S", "Thunderstorms", 80, 92, 1002.0)
            ),
            emptyList()
        )

        assertTrue(scores.first().score > scores.last().score)
        assertEquals("Excellent", scores.first().rating)
    }
}
