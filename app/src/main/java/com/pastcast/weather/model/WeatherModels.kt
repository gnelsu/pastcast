package com.pastcast.weather.model

data class WeatherLocation(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val source: String = "Manual"
)

data class HourlyWeather(
    val time: String,
    val temperature: Double?,
    val humidity: Double?,
    val precipitation: Double?,
    val windSpeed: Double?,
    val pressure: Double?,
    val source: String
)

data class DailyWeatherSummary(
    val date: String,
    val high: Double?,
    val low: Double?,
    val totalPrecipitation: Double,
    val maxWind: Double?,
    val avgHumidity: Int?,
    val pressureChange: Double?,
    val events: List<String>
)

data class ForecastPeriod(
    val name: String,
    val startTime: String?,
    val endTime: String?,
    val temperature: Int?,
    val unit: String,
    val windSpeed: String?,
    val windDirection: String?,
    val shortForecast: String,
    val detailedForecast: String?,
    val isDaytime: Boolean,
    val uvIndex: Double? = null,
    val airQualityIndex: Int? = null,
    val sunrise: String? = null,
    val sunset: String? = null,
    val moonPhase: Double? = null
)

data class HourlyForecast(
    val startTime: String,
    val endTime: String?,
    val temperature: Int?,
    val unit: String,
    val windSpeed: String?,
    val windDirection: String?,
    val shortForecast: String,
    val probabilityOfPrecipitation: Int?,
    val relativeHumidity: Int?,
    val pressure: Double? = null,
    val uvIndex: Double? = null,
    val airQualityIndex: Int? = null,
    val isDaylight: Boolean? = null
)

data class MarineForecast(
    val time: String,
    val waveHeight: Double?,
    val waveDirection: Double?,
    val wavePeriod: Double?,
    val swellHeight: Double?,
    val swellDirection: Double?,
    val swellPeriod: Double?,
    val tideHeight: Double?,
    val waterTemperature: Double?
)

data class FishingScore(
    val timeKey: String,
    val label: String,
    val score: Int,
    val rating: String,
    val reasons: List<String>
)

data class WeatherAlert(
    val id: String,
    val event: String,
    val headline: String,
    val severity: String,
    val urgency: String,
    val certainty: String,
    val area: String,
    val effective: String?,
    val ends: String?,
    val instruction: String,
    val description: String,
    val type: AlertType
)

data class SpcOutlook(
    val day: String,
    val headline: String,
    val riskCategory: String,
    val summary: String,
    val validPeriod: String?,
    val issued: String?,
    val url: String
)

enum class AlertType {
    Advisory,
    Watch,
    Warning,
    Emergency
}

data class WeekSummary(
    val high: Double?,
    val low: Double?,
    val precipitation: Double,
    val strongestWind: Double?,
    val notableEvents: List<String>
)

data class WeatherBundle(
    val location: WeatherLocation,
    val hourly: List<HourlyWeather>,
    val daily: List<DailyWeatherSummary>,
    val forecast: List<ForecastPeriod>,
    val hourlyForecast: List<HourlyForecast>,
    val alerts: List<WeatherAlert>,
    val summary: WeekSummary,
    val todayChange: String,
    val fetchedAt: String,
    val sources: List<String>,
    val spcOutlooks: List<SpcOutlook> = emptyList(),
    val marineForecast: List<MarineForecast> = emptyList(),
    val errors: List<String> = emptyList()
)
