package com.pastcast.weather.data

import com.pastcast.weather.model.DailyWeatherSummary
import com.pastcast.weather.model.AlertType
import com.pastcast.weather.model.FishingScore
import com.pastcast.weather.model.HourlyForecast
import com.pastcast.weather.model.HourlyWeather
import com.pastcast.weather.model.WeatherAlert
import com.pastcast.weather.model.WeekSummary
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object WeatherCalculations {
    fun dailySummaries(hourly: List<HourlyWeather>): List<DailyWeatherSummary> {
        return hourly.groupBy { it.time.take(10) }.map { (date, rows) ->
            val temps = rows.mapNotNull { it.temperature }
            val winds = rows.mapNotNull { it.windSpeed }
            val humidity = rows.mapNotNull { it.humidity }
            val pressure = rows.mapNotNull { it.pressure }
            val rain = rows.sumOf { it.precipitation ?: 0.0 }

            DailyWeatherSummary(
                date = date,
                high = temps.maxOrNull(),
                low = temps.minOrNull(),
                totalPrecipitation = rain.round2(),
                maxWind = winds.maxOrNull(),
                avgHumidity = humidity.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                pressureChange = if (pressure.size > 1) (pressure.last() - pressure.first()).round2() else null,
                events = inferEvents(temps, winds, rain)
            )
        }.sortedBy { it.date }
    }

    fun weekSummary(daily: List<DailyWeatherSummary>): WeekSummary {
        return WeekSummary(
            high = daily.mapNotNull { it.high }.maxOrNull(),
            low = daily.mapNotNull { it.low }.minOrNull(),
            precipitation = daily.sumOf { it.totalPrecipitation }.round2(),
            strongestWind = daily.mapNotNull { it.maxWind }.maxOrNull(),
            notableEvents = daily.flatMap { day ->
                day.events.map { "${formatDay(day.date)}: $it" }
            }.take(5)
        )
    }

    fun todayVsYesterday(daily: List<DailyWeatherSummary>): String {
        if (daily.size < 2) return "Not enough history yet."
        val today = daily.last()
        val yesterday = daily[daily.lastIndex - 1]
        val tempDelta = ((today.high ?: 0.0) - (yesterday.high ?: 0.0)).roundToInt()
        val rainDelta = ((today.totalPrecipitation) - (yesterday.totalPrecipitation)).round2()
        val windDelta = ((today.maxWind ?: 0.0) - (yesterday.maxWind ?: 0.0)).roundToInt()

        val temp = if (tempDelta == 0) "about the same high temperature" else "${abs(tempDelta)}° ${if (tempDelta > 0) "warmer" else "cooler"} peak temperature"
        val rain = if (rainDelta == 0.0) "similar precipitation" else "${abs(rainDelta)} in ${if (rainDelta > 0) "more" else "less"} precipitation"
        val wind = if (windDelta == 0) "winds about unchanged" else "winds ${abs(windDelta)} mph ${if (windDelta > 0) "stronger" else "lighter"}"
        return "Compared with yesterday: $temp, $rain, and $wind."
    }

    fun formatDay(date: String): String {
        val parsed = LocalDate.parse(date)
        return parsed.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))
    }

    fun hourlyFishingScores(hours: List<HourlyForecast>, alerts: List<WeatherAlert>): List<FishingScore> {
        val alertPenalty = fishingAlertPenalty(alerts)
        return hours.take(72).map { hour ->
            val parsed = runCatching { OffsetDateTime.parse(hour.startTime) }.getOrNull()
            val hourOfDay = parsed?.hour
            val reasons = mutableListOf<String>()
            var score = 64

            val wind = hour.windSpeed?.firstNumber()
            when {
                wind == null -> reasons += "wind unavailable"
                wind <= 10 -> { score += 12; reasons += "light wind" }
                wind <= 16 -> { score += 5; reasons += "manageable wind" }
                wind <= 24 -> { score -= 12; reasons += "wind may make fishing harder" }
                else -> { score -= 28; reasons += "strong wind" }
            }

            val rain = hour.probabilityOfPrecipitation
            when {
                rain == null -> reasons += "rain chance unavailable"
                rain <= 20 -> { score += 8; reasons += "low rain chance" }
                rain <= 50 -> { score += 2; reasons += "some rain chance" }
                else -> { score -= 12; reasons += "higher rain chance" }
            }

            val temp = hour.temperature
            when {
                temp == null -> reasons += "temperature unavailable"
                temp in 55..82 -> { score += 8; reasons += "comfortable temperature" }
                temp in 45..90 -> { score += 2; reasons += "usable temperature" }
                else -> { score -= 8; reasons += "less comfortable temperature" }
            }

            val text = hour.shortForecast.lowercase()
            if ("thunder" in text || "storm" in text) {
                score -= 35
                reasons += "storm risk"
            } else if ("showers" in text || "rain" in text) {
                score -= 6
                reasons += "wet conditions possible"
            }

            hour.pressure?.let {
                if (it in 1010.0..1023.0) {
                    score += 5
                    reasons += "steady pressure range"
                }
            }

            if (hourOfDay != null && (hourOfDay in 5..9 || hourOfDay in 17..20)) {
                score += 7
                reasons += "prime low-light window"
            }

            if (alertPenalty > 0) {
                score -= alertPenalty
                reasons += "active weather alert nearby"
            }

            val bounded = score.coerceIn(0, 100)
            FishingScore(
                timeKey = hour.startTime,
                label = parsed?.format(DateTimeFormatter.ofPattern("EEE h a", Locale.US)) ?: hour.startTime.take(16).replace("T", " "),
                score = bounded,
                rating = fishingRating(bounded),
                reasons = reasons.distinct().take(4)
            )
        }
    }

    fun dailyFishingScores(hours: List<HourlyForecast>, alerts: List<WeatherAlert>): List<FishingScore> {
        return hourlyFishingScores(hours, alerts)
            .groupBy { it.timeKey.take(10) }
            .map { (date, scores) ->
                val best = scores.maxByOrNull { it.score }
                val average = scores.map { it.score }.average().roundToInt()
                FishingScore(
                    timeKey = date,
                    label = runCatching { formatDay(date) }.getOrDefault(date),
                    score = average,
                    rating = fishingRating(average),
                    reasons = listOfNotNull(
                        best?.let { "best window ${it.label}" },
                        best?.reasons?.firstOrNull(),
                        scores.flatMap { it.reasons }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                    ).distinct().take(3)
                )
            }
            .sortedBy { it.timeKey }
    }

    private fun inferEvents(temps: List<Double>, winds: List<Double>, rain: Double): List<String> {
        val events = mutableListOf<String>()
        if (rain >= 0.5) events += "soaking rain"
        if ((winds.maxOrNull() ?: 0.0) >= 30.0) events += "strong wind"
        val swing = (temps.maxOrNull() ?: 0.0) - (temps.minOrNull() ?: 0.0)
        if (swing >= 25.0) events += "large temperature swing"
        return events.ifEmpty { listOf("quiet weather") }
    }

    private fun Double.round2(): Double = kotlin.math.round(this * 100.0) / 100.0

    private fun fishingRating(score: Int): String = when {
        score >= 80 -> "Excellent"
        score >= 68 -> "Good"
        score >= 52 -> "Fair"
        else -> "Poor"
    }

    private fun fishingAlertPenalty(alerts: List<WeatherAlert>): Int {
        return alerts.maxOfOrNull {
            when (it.type) {
                AlertType.Emergency -> 60
                AlertType.Warning -> 40
                AlertType.Watch -> 22
                AlertType.Advisory -> 10
            }
        } ?: 0
    }

    private fun String.firstNumber(): Int? = Regex("""\d+""").find(this)?.value?.toIntOrNull()
}
