package com.pastcast.weather.data

import com.pastcast.weather.model.AlertType
import com.pastcast.weather.model.ForecastPeriod
import com.pastcast.weather.model.HourlyForecast
import com.pastcast.weather.model.HourlyWeather
import com.pastcast.weather.model.MarineForecast
import com.pastcast.weather.model.SpcOutlook
import com.pastcast.weather.model.WeatherAlert
import com.pastcast.weather.model.WeatherBundle
import com.pastcast.weather.model.WeatherLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

class WeatherApiService(
    private val userAgent: String = "FarmerCastWeather/1.0 Android (contact: support@example.com)"
) {
    suspend fun searchLocations(query: String): List<WeatherLocation> = withContext(Dispatchers.IO) {
        val cleanedQuery = query.trim()
        val zipResults = runCatching { searchZipLocation(cleanedQuery) }.getOrElse { emptyList() }
        if (zipResults.isNotEmpty()) return@withContext zipResults

        val results = buildList {
            addAll(runCatching { searchOpenMeteoLocations(cleanedQuery) }.getOrElse { emptyList() })
            addAll(runCatching { searchCensusLocations(cleanedQuery) }.getOrElse { emptyList() })
            addAll(searchKnownUsCities(cleanedQuery))
        }

        return@withContext results
            .distinctBy { "${it.latitude.roundKey()}:${it.longitude.roundKey()}" }
            .sortedWith(compareByDescending<WeatherLocation> { it.name.cityMatchScore(cleanedQuery) }.thenBy { it.name })
            .take(12)
    }

    private fun searchZipLocation(query: String): List<WeatherLocation> {
        val zip = Regex("""\b\d{5}\b""").find(query)?.value ?: return emptyList()
        val json = JSONObject(get("https://api.zippopotam.us/us/$zip"))
        val places = json.optJSONArray("places") ?: return emptyList()
        return places.mapObjects().map { place ->
            val city = place.optString("place name")
            val state = place.optString("state abbreviation")
            WeatherLocation(
                name = listOf(city, state, zip).filter { it.isNotBlank() }.joinToString(", "),
                latitude = place.optString("latitude").toDoubleOrNull() ?: 0.0,
                longitude = place.optString("longitude").toDoubleOrNull() ?: 0.0,
                source = "ZIP lookup"
            )
        }.filter { it.latitude != 0.0 || it.longitude != 0.0 }
    }

    private fun searchOpenMeteoLocations(query: String): List<WeatherLocation> {
        return query.searchVariants().flatMap { variant ->
            val url = "https://geocoding-api.open-meteo.com/v1/search" +
                "?name=${variant.urlEncode()}&count=20&language=en&format=json"
            val results = JSONObject(get(url)).optJSONArray("results") ?: JSONArray()
            results.mapObjects()
        }
            .filter { it.optString("country_code") == "US" || it.optString("country") == "United States" }
            .map { item ->
                val admin = listOf(item.optString("admin1"), item.optString("admin2"))
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(", ")
                WeatherLocation(
                    name = listOf(item.optString("name"), admin)
                        .filter { it.isNotBlank() }
                        .joinToString(", "),
                    latitude = item.optDouble("latitude"),
                    longitude = item.optDouble("longitude"),
                    source = "Open-Meteo Geocoding"
                )
            }
            .distinctBy { "${it.name}:${it.latitude.roundKey()}:${it.longitude.roundKey()}" }
            .take(12)
    }

    private fun searchCensusLocations(query: String): List<WeatherLocation> {
        return query.searchVariants().flatMap { variant ->
            val url = "https://geocoding.geo.census.gov/geocoder/locations/onelineaddress" +
                "?address=${variant.urlEncode()}&benchmark=Public_AR_Current&format=json"
            val json = JSONObject(get(url))
            json.getJSONObject("result")
                .getJSONArray("addressMatches")
                .mapObjects()
                .mapNotNull { item ->
                    val coordinates = item.optJSONObject("coordinates") ?: return@mapNotNull null
                    WeatherLocation(
                        name = item.optString("matchedAddress", variant),
                        latitude = coordinates.optDouble("y"),
                        longitude = coordinates.optDouble("x"),
                        source = "U.S. Census Geocoder"
                    )
                }
            }
            .distinctBy { "${it.latitude.roundKey()}:${it.longitude.roundKey()}" }
            .take(12)
    }

    suspend fun loadWeather(location: WeatherLocation): WeatherBundle = coroutineScope {
        val history = async { loadHistory(location.latitude, location.longitude) }
        val forecast = async { loadForecast(location.latitude, location.longitude) }
        val hourlyForecast = async { loadHourlyForecastWithFallback(location.latitude, location.longitude) }
        val extras = async { loadForecastExtras(location.latitude, location.longitude) }
        val alerts = async { loadAlerts(location.latitude, location.longitude) }
        val spcOutlooks = async { loadSpcOutlooks() }
        val marineForecast = async { loadMarineForecast(location.latitude, location.longitude) }

        val hourly = runCatching { history.await() }.getOrElse { emptyList() }
        val forecastExtras = runCatching { extras.await() }.getOrElse { ForecastExtras.Empty }
        val periods = runCatching { forecast.await() }.getOrElse { emptyList() }
            .withDailyExtras(forecastExtras.daily)
        val forecastHours = runCatching { hourlyForecast.await() }.getOrElse { emptyList() }
            .withHourlyExtras(forecastExtras.hourly)
        val activeAlerts = runCatching { alerts.await() }.getOrElse { emptyList() }
        val outlooks = runCatching { spcOutlooks.await() }.getOrElse { emptyList() }
        val marine = runCatching { marineForecast.await() }.getOrElse { emptyList() }
        val daily = WeatherCalculations.dailySummaries(hourly)

        WeatherBundle(
            location = location,
            hourly = hourly,
            daily = daily,
            forecast = periods,
            hourlyForecast = forecastHours,
            alerts = activeAlerts,
            summary = WeatherCalculations.weekSummary(daily),
            todayChange = WeatherCalculations.todayVsYesterday(daily),
            fetchedAt = OffsetDateTime.now().toString(),
            sources = listOf("National Weather Service", "NOAA Storm Prediction Center", "Open-Meteo Historical Weather API", "Open-Meteo Forecast API", "Open-Meteo Air Quality API", "Open-Meteo Marine Weather API", "U.S. Census Geocoder", "ZIP lookup"),
            spcOutlooks = outlooks,
            marineForecast = marine
        )
    }

    private suspend fun loadMarineForecast(lat: Double, lon: Double): List<MarineForecast> = withContext(Dispatchers.IO) {
        val url = "https://marine-api.open-meteo.com/v1/marine" +
            "?latitude=$lat&longitude=$lon&timezone=auto&forecast_days=7&length_unit=imperial" +
            "&hourly=wave_height,wave_direction,wave_period,swell_wave_height,swell_wave_direction,swell_wave_period,sea_level_height_msl,sea_surface_temperature"
        val hourly = JSONObject(get(url)).optJSONObject("hourly") ?: return@withContext emptyList()
        val times = hourly.optJSONArray("time") ?: return@withContext emptyList()
        List(times.length()) { index ->
            val celsius = hourly.optNullableDoubleArray("sea_surface_temperature", index)
            MarineForecast(
                time = times.optString(index),
                waveHeight = hourly.optNullableDoubleArray("wave_height", index),
                waveDirection = hourly.optNullableDoubleArray("wave_direction", index),
                wavePeriod = hourly.optNullableDoubleArray("wave_period", index),
                swellHeight = hourly.optNullableDoubleArray("swell_wave_height", index),
                swellDirection = hourly.optNullableDoubleArray("swell_wave_direction", index),
                swellPeriod = hourly.optNullableDoubleArray("swell_wave_period", index),
                tideHeight = hourly.optNullableDoubleArray("sea_level_height_msl", index),
                waterTemperature = celsius?.let { it * 9.0 / 5.0 + 32.0 }
            )
        }.filter { it.waveHeight != null || it.swellHeight != null || it.waterTemperature != null }
    }

    private suspend fun loadHistory(lat: Double, lon: Double): List<HourlyWeather> = withContext(Dispatchers.IO) {
        val end = LocalDate.now().minusDays(1)
        val start = end.minusDays(6)
        val url = "https://archive-api.open-meteo.com/v1/archive" +
            "?latitude=$lat&longitude=$lon&start_date=$start&end_date=$end" +
            "&temperature_unit=fahrenheit&wind_speed_unit=mph&precipitation_unit=inch&timezone=auto" +
            "&hourly=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m,surface_pressure"
        val hourly = JSONObject(get(url)).getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        return@withContext times.mapIndexed { index, time ->
            HourlyWeather(
                time = time,
                temperature = hourly.optDoubleArray("temperature_2m", index),
                humidity = hourly.optDoubleArray("relative_humidity_2m", index),
                precipitation = hourly.optDoubleArray("precipitation", index),
                windSpeed = hourly.optDoubleArray("wind_speed_10m", index),
                pressure = hourly.optDoubleArray("surface_pressure", index),
                source = "Open-Meteo historical archive"
            )
        }
    }

    private suspend fun loadForecast(lat: Double, lon: Double): List<ForecastPeriod> = withContext(Dispatchers.IO) {
        val point = JSONObject(getNws("https://api.weather.gov/points/$lat,$lon"))
        val forecastUrl = point.getJSONObject("properties").optString("forecast")
        if (forecastUrl.isBlank()) return@withContext emptyList()
        val periods = JSONObject(getNws(forecastUrl)).getJSONObject("properties").getJSONArray("periods")
        periods.mapObjects().take(14).map { item ->
            ForecastPeriod(
                name = item.optString("name"),
                startTime = item.optString("startTime"),
                endTime = item.optString("endTime"),
                temperature = if (item.has("temperature")) item.optInt("temperature") else null,
                unit = item.optString("temperatureUnit", "F"),
                windSpeed = item.optString("windSpeed"),
                windDirection = item.optString("windDirection"),
                shortForecast = item.optString("shortForecast", "Forecast unavailable"),
                detailedForecast = item.optString("detailedForecast"),
                isDaytime = item.optBoolean("isDaytime", true)
            )
        }
    }

    private suspend fun loadHourlyForecast(lat: Double, lon: Double): List<HourlyForecast> = withContext(Dispatchers.IO) {
        val point = JSONObject(getNws("https://api.weather.gov/points/$lat,$lon"))
        val forecastHourlyUrl = point.getJSONObject("properties").optString("forecastHourly")
        if (forecastHourlyUrl.isBlank()) return@withContext emptyList()
        val periods = JSONObject(getNws(forecastHourlyUrl)).getJSONObject("properties").getJSONArray("periods")
        periods.mapObjects().take(168).map { item ->
            HourlyForecast(
                startTime = item.optString("startTime"),
                endTime = item.nullableString("endTime"),
                temperature = if (item.has("temperature")) item.optInt("temperature") else null,
                unit = item.optString("temperatureUnit", "F"),
                windSpeed = item.nullableString("windSpeed"),
                windDirection = item.nullableString("windDirection"),
                shortForecast = item.optString("shortForecast", "Forecast unavailable"),
                probabilityOfPrecipitation = item.optJSONObject("probabilityOfPrecipitation")?.optNullableInt("value"),
                relativeHumidity = item.optJSONObject("relativeHumidity")?.optNullableInt("value"),
                pressure = null
            )
        }
    }

    private suspend fun loadHourlyForecastWithFallback(lat: Double, lon: Double): List<HourlyForecast> {
        val nwsHours = runCatching { loadHourlyForecast(lat, lon) }.getOrElse { emptyList() }
        return nwsHours.ifEmpty { loadOpenMeteoHourlyForecast(lat, lon) }
    }

    private suspend fun loadOpenMeteoHourlyForecast(lat: Double, lon: Double): List<HourlyForecast> = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon&temperature_unit=fahrenheit&wind_speed_unit=mph&precipitation_unit=inch" +
            "&timezone=auto&forecast_days=7&hourly=temperature_2m,relative_humidity_2m,precipitation_probability,wind_speed_10m,surface_pressure,weather_code,uv_index,is_day"
        val hourly = JSONObject(get(url)).getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val zone = ZoneId.systemDefault()
        times.mapIndexedForecast { index, time ->
            val start = java.time.LocalDateTime.parse(time).atZone(zone).toOffsetDateTime()
            HourlyForecast(
                startTime = start.toString(),
                endTime = start.plusHours(1).toString(),
                temperature = hourly.optNullableDoubleArray("temperature_2m", index)?.toInt(),
                unit = "F",
                windSpeed = hourly.optNullableDoubleArray("wind_speed_10m", index)?.let { "${it.toInt()} mph" },
                windDirection = null,
                shortForecast = weatherCodeText(hourly.optNullableIntArray("weather_code", index)),
                probabilityOfPrecipitation = hourly.optNullableIntArray("precipitation_probability", index),
                relativeHumidity = hourly.optNullableIntArray("relative_humidity_2m", index),
                pressure = hourly.optNullableDoubleArray("surface_pressure", index),
                uvIndex = hourly.optNullableDoubleArray("uv_index", index),
                isDaylight = hourly.optNullableIntArray("is_day", index)?.let { it == 1 }
            )
        }.take(168)
    }

    private suspend fun loadForecastExtras(lat: Double, lon: Double): ForecastExtras = withContext(Dispatchers.IO) {
        val weatherUrl = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon&timezone=auto&forecast_days=7" +
            "&daily=sunrise,sunset,uv_index_max&hourly=uv_index,is_day"
        val weather = runCatching { JSONObject(get(weatherUrl)) }.getOrNull()
        val dailyExtras = weather?.optJSONObject("daily")?.let { daily ->
            val times = daily.optJSONArray("time") ?: JSONArray()
            List(times.length()) { index ->
                val date = times.optString(index)
                date to DailyForecastExtra(
                    uvIndex = daily.optNullableDoubleArray("uv_index_max", index),
                    sunrise = daily.optNullableStringArray("sunrise", index),
                    sunset = daily.optNullableStringArray("sunset", index),
                    moonPhase = moonPhaseForDate(date),
                    airQualityIndex = null
                )
            }.toMap()
        } ?: emptyMap()
        val hourlyExtras = weather?.optJSONObject("hourly")?.let { hourly ->
            val times = hourly.optJSONArray("time") ?: JSONArray()
            List(times.length()) { index ->
                val time = times.optString(index)
                hourKey(time) to HourlyForecastExtra(
                    uvIndex = hourly.optNullableDoubleArray("uv_index", index),
                    airQualityIndex = null,
                    isDaylight = hourly.optNullableIntArray("is_day", index)?.let { it == 1 }
                )
            }.toMap()
        } ?: emptyMap()
        val airQuality = runCatching { loadAirQualityExtras(lat, lon) }.getOrElse { ForecastExtras.Empty }
        ForecastExtras(
            daily = dailyExtras.mergeDailyAirQuality(airQuality.daily),
            hourly = hourlyExtras.mergeHourlyAirQuality(airQuality.hourly)
        )
    }

    private suspend fun loadAirQualityExtras(lat: Double, lon: Double): ForecastExtras = withContext(Dispatchers.IO) {
        val url = "https://air-quality-api.open-meteo.com/v1/air-quality" +
            "?latitude=$lat&longitude=$lon&timezone=auto&forecast_days=7&hourly=us_aqi"
        val hourly = JSONObject(get(url)).getJSONObject("hourly")
        val times = hourly.optJSONArray("time") ?: JSONArray()
        val hourlyExtras = List(times.length()) { index ->
            val time = times.optString(index)
            hourKey(time) to HourlyForecastExtra(
                uvIndex = null,
                airQualityIndex = hourly.optNullableIntArray("us_aqi", index),
                isDaylight = null
            )
        }.toMap()
        val dailyExtras = hourlyExtras.entries
            .groupBy { it.key.take(10) }
            .mapValues { (_, entries) ->
                DailyForecastExtra(
                    uvIndex = null,
                    sunrise = null,
                    sunset = null,
                    moonPhase = null,
                    airQualityIndex = entries.mapNotNull { it.value.airQualityIndex }.maxOrNull()
                )
            }
        ForecastExtras(daily = dailyExtras, hourly = hourlyExtras)
    }

    private suspend fun loadAlerts(lat: Double, lon: Double): List<WeatherAlert> = withContext(Dispatchers.IO) {
        val features = JSONObject(getNws("https://api.weather.gov/alerts/active?point=$lat,$lon"))
            .optJSONArray("features") ?: JSONArray()
        features.mapObjects().map { feature ->
            val props = feature.optJSONObject("properties") ?: JSONObject()
            val event = props.optString("event", "Weather alert")
            val severity = props.optString("severity", "Unknown")
            WeatherAlert(
                id = feature.optString("id", event),
                event = event,
                headline = props.optString("headline", event),
                severity = severity,
                urgency = props.optString("urgency", "Unknown"),
                certainty = props.optString("certainty", "Unknown"),
                area = props.optString("areaDesc", "Affected area unavailable"),
                effective = props.nullableString("effective"),
                ends = props.nullableString("ends") ?: props.nullableString("expires"),
                instruction = props.optString("instruction", "Follow guidance from local officials and the National Weather Service."),
                description = props.optString("description", ""),
                type = alertType(event, severity)
            )
        }
    }

    private suspend fun loadSpcOutlooks(): List<SpcOutlook> = withContext(Dispatchers.IO) {
        listOf(
            "Day 1" to "https://www.spc.noaa.gov/products/outlook/day1otlk.html",
            "Day 2" to "https://www.spc.noaa.gov/products/outlook/day2otlk.html",
            "Day 3" to "https://www.spc.noaa.gov/products/outlook/day3otlk.html"
        ).mapNotNull { (day, url) ->
            runCatching { parseSpcOutlook(day, url, get(url)) }.getOrNull()
        }
    }

    private fun parseSpcOutlook(day: String, url: String, html: String): SpcOutlook {
        val text = html
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")

        val discussion = text.substringAfter("Forecast Discussion", text)
        val headline = discussion.lines()
            .firstOrNull { it.contains("Convective Outlook", ignoreCase = true) }
            ?: "$day Convective Outlook"
        val issued = text.lines().firstOrNull { it.startsWith("Updated:", ignoreCase = true) }
        val valid = discussion.lines().firstOrNull { it.startsWith("Valid ", ignoreCase = true) }
        val riskCategory = highestSpcRisk(discussion)
        val summary = discussion
            .substringAfter("...SUMMARY...", "")
            .substringBefore("\n...")
            .lines()
            .joinToString(" ") { it.trim() }
            .replace(Regex("\\s+"), " ")
            .takeIf { it.isNotBlank() }
            ?: firstSpcRiskStatement(discussion)
            ?: "SPC outlook text is available from the official product page."

        return SpcOutlook(
            day = day,
            headline = headline,
            riskCategory = riskCategory,
            summary = summary,
            validPeriod = valid,
            issued = issued,
            url = url
        )
    }

    private fun getNws(url: String): String = get(url, mapOf("User-Agent" to userAgent, "Accept" to "application/geo+json"))

    private fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
        return connection.inputStream.bufferedReader().use { it.readText() }
    }

    private fun alertType(event: String, severity: String): AlertType {
        val text = "$event $severity".lowercase()
        return when {
            "emergency" in text || severity == "Extreme" -> AlertType.Emergency
            "warning" in text || severity == "Severe" -> AlertType.Warning
            "watch" in text -> AlertType.Watch
            else -> AlertType.Advisory
        }
    }

    private fun highestSpcRisk(text: String): String {
        val outlookText = text.take(3_000).uppercase()
        return listOf("HIGH", "MODERATE", "ENHANCED", "SLIGHT", "MARGINAL", "GENERAL")
            .firstOrNull { "$it RISK" in outlookText || "$it RISK OF SEVERE" in outlookText }
            ?: "No organized severe risk"
    }

    private fun firstSpcRiskStatement(text: String): String? {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.contains("THERE IS", ignoreCase = true) && it.contains("RISK", ignoreCase = true) }
        if (start == -1) return null
        return lines.drop(start)
            .takeWhile { !it.contains("...SUMMARY...", ignoreCase = true) }
            .joinToString(" ") { it.trim('.') }
            .replace(Regex("\\s+"), " ")
            .takeIf { it.isNotBlank() }
    }
}

private data class ForecastExtras(
    val daily: Map<String, DailyForecastExtra>,
    val hourly: Map<String, HourlyForecastExtra>
) {
    companion object {
        val Empty = ForecastExtras(emptyMap(), emptyMap())
    }
}

private data class DailyForecastExtra(
    val uvIndex: Double?,
    val airQualityIndex: Int?,
    val sunrise: String?,
    val sunset: String?,
    val moonPhase: Double?
)

private data class HourlyForecastExtra(
    val uvIndex: Double?,
    val airQualityIndex: Int?,
    val isDaylight: Boolean?
)

private fun List<ForecastPeriod>.withDailyExtras(extras: Map<String, DailyForecastExtra>): List<ForecastPeriod> = map { period ->
    val extra = period.startTime?.take(10)?.let { extras[it] }
    period.copy(
        uvIndex = extra?.uvIndex,
        airQualityIndex = extra?.airQualityIndex,
        sunrise = extra?.sunrise,
        sunset = extra?.sunset,
        moonPhase = extra?.moonPhase ?: period.startTime?.take(10)?.let { moonPhaseForDate(it) }
    )
}

private fun List<HourlyForecast>.withHourlyExtras(extras: Map<String, HourlyForecastExtra>): List<HourlyForecast> = map { hour ->
    val extra = extras[hourKey(hour.startTime)]
    if (extra == null) hour else hour.copy(
        uvIndex = hour.uvIndex ?: extra.uvIndex,
        airQualityIndex = extra.airQualityIndex,
        isDaylight = hour.isDaylight ?: extra.isDaylight
    )
}

private fun Map<String, DailyForecastExtra>.mergeDailyAirQuality(
    airQuality: Map<String, DailyForecastExtra>
): Map<String, DailyForecastExtra> {
    val allKeys = keys + airQuality.keys
    return allKeys.associateWith { key ->
        val weather = this[key]
        val aq = airQuality[key]
        DailyForecastExtra(
            uvIndex = weather?.uvIndex,
            airQualityIndex = aq?.airQualityIndex ?: weather?.airQualityIndex,
            sunrise = weather?.sunrise,
            sunset = weather?.sunset,
            moonPhase = weather?.moonPhase
        )
    }
}

private fun Map<String, HourlyForecastExtra>.mergeHourlyAirQuality(
    airQuality: Map<String, HourlyForecastExtra>
): Map<String, HourlyForecastExtra> {
    val allKeys = keys + airQuality.keys
    return allKeys.associateWith { key ->
        val weather = this[key]
        val aq = airQuality[key]
        HourlyForecastExtra(
            uvIndex = weather?.uvIndex,
            airQualityIndex = aq?.airQualityIndex ?: weather?.airQualityIndex,
            isDaylight = weather?.isDaylight
        )
    }
}

private fun hourKey(value: String): String = runCatching {
    OffsetDateTime.parse(value).toLocalDateTime().toString().take(13)
}.getOrElse {
    value.take(13)
}

private fun moonPhaseForDate(date: String): Double? = runCatching {
    val daysSinceKnownNewMoon = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.of(2000, 1, 6), LocalDate.parse(date))
    val cycle = 29.53058867
    ((daysSinceKnownNewMoon % cycle) + cycle) % cycle / cycle
}.getOrNull()

private fun JSONArray.mapObjects(): List<JSONObject> = List(length()) { getJSONObject(it) }
private fun JSONArray.mapIndexed(block: (Int, String) -> HourlyWeather): List<HourlyWeather> = List(length()) { block(it, getString(it)) }
private fun JSONArray.mapIndexedForecast(block: (Int, String) -> HourlyForecast): List<HourlyForecast> = List(length()) { block(it, getString(it)) }
private fun JSONObject.optDoubleArray(name: String, index: Int): Double? {
    val array = optJSONArray(name) ?: return null
    return if (array.isNull(index)) null else array.optDouble(index)
}
private fun JSONObject.optNullableDoubleArray(name: String, index: Int): Double? {
    val array = optJSONArray(name) ?: return null
    return if (array.isNull(index)) null else array.optDouble(index)
}
private fun JSONObject.optNullableIntArray(name: String, index: Int): Int? {
    val array = optJSONArray(name) ?: return null
    return if (array.isNull(index)) null else array.optInt(index)
}
private fun JSONObject.optNullableStringArray(name: String, index: Int): String? {
    val array = optJSONArray(name) ?: return null
    return if (array.isNull(index)) null else array.optString(index).takeIf { it.isNotBlank() }
}
private fun JSONObject.optNullableInt(name: String): Int? = if (!has(name) || isNull(name)) null else optInt(name)
private fun JSONObject.nullableString(name: String): String? = optString(name).takeIf { it.isNotBlank() && it != "null" }
private fun String.urlEncode(): String = java.net.URLEncoder.encode(this, "UTF-8")
private fun Double.roundKey(): String = "%.3f".format(java.util.Locale.US, this)
private fun String.normalizedSearchKey(): String = lowercase()
    .replace(Regex("""[^a-z0-9 ]"""), " ")
    .replace(Regex("""\s+"""), " ")
    .trim()

private fun String.searchVariants(): List<String> {
    val cleaned = trim().replace(Regex("""\s+"""), " ")
    if (cleaned.isBlank()) return emptyList()
    val variants = mutableListOf(cleaned)
    if (!cleaned.contains(",")) {
        variants += "$cleaned, United States"
        variants += "$cleaned USA"
    }
    val stateHint = knownStateForCity(cleaned)
    if (stateHint != null && !cleaned.contains(",")) {
        variants += "$cleaned, $stateHint"
    }
    return variants.distinct()
}

private fun String.cityMatchScore(query: String): Int {
    val nameKey = normalizedSearchKey()
    val queryKey = query.normalizedSearchKey()
    return when {
        nameKey == queryKey -> 4
        nameKey.startsWith("$queryKey ") || nameKey.startsWith("$queryKey,") -> 3
        queryKey in nameKey -> 2
        else -> 0
    }
}

private fun searchKnownUsCities(query: String): List<WeatherLocation> {
    val key = query.normalizedSearchKey()
    return knownUsCities.filter { city ->
        val cityKey = city.name.normalizedSearchKey()
        cityKey == key || cityKey.startsWith("$key ") || key in cityKey
    }
}

private fun knownStateForCity(query: String): String? {
    val key = query.normalizedSearchKey()
    return knownUsCities.firstOrNull { it.name.normalizedSearchKey().startsWith("$key ") }
        ?.name
        ?.substringAfter(", ", "")
        ?.substringBefore(",")
}

private val knownUsCities = listOf(
    WeatherLocation("San Francisco, CA", 37.7749, -122.4194, "Built-in city fallback"),
    WeatherLocation("San Diego, CA", 32.7157, -117.1611, "Built-in city fallback"),
    WeatherLocation("San Jose, CA", 37.3382, -121.8863, "Built-in city fallback"),
    WeatherLocation("Los Angeles, CA", 34.0522, -118.2437, "Built-in city fallback"),
    WeatherLocation("Sacramento, CA", 38.5816, -121.4944, "Built-in city fallback"),
    WeatherLocation("Fresno, CA", 36.7378, -119.7871, "Built-in city fallback"),
    WeatherLocation("New York, NY", 40.7128, -74.0060, "Built-in city fallback"),
    WeatherLocation("Chicago, IL", 41.8781, -87.6298, "Built-in city fallback"),
    WeatherLocation("Houston, TX", 29.7604, -95.3698, "Built-in city fallback"),
    WeatherLocation("Phoenix, AZ", 33.4484, -112.0740, "Built-in city fallback"),
    WeatherLocation("Philadelphia, PA", 39.9526, -75.1652, "Built-in city fallback"),
    WeatherLocation("San Antonio, TX", 29.4252, -98.4946, "Built-in city fallback"),
    WeatherLocation("Dallas, TX", 32.7767, -96.7970, "Built-in city fallback"),
    WeatherLocation("Austin, TX", 30.2672, -97.7431, "Built-in city fallback"),
    WeatherLocation("Jacksonville, FL", 30.3322, -81.6557, "Built-in city fallback"),
    WeatherLocation("Fort Worth, TX", 32.7555, -97.3308, "Built-in city fallback"),
    WeatherLocation("Columbus, OH", 39.9612, -82.9988, "Built-in city fallback"),
    WeatherLocation("Charlotte, NC", 35.2271, -80.8431, "Built-in city fallback"),
    WeatherLocation("Indianapolis, IN", 39.7684, -86.1581, "Built-in city fallback"),
    WeatherLocation("Seattle, WA", 47.6062, -122.3321, "Built-in city fallback"),
    WeatherLocation("Denver, CO", 39.7392, -104.9903, "Built-in city fallback"),
    WeatherLocation("Washington, DC", 38.9072, -77.0369, "Built-in city fallback"),
    WeatherLocation("Boston, MA", 42.3601, -71.0589, "Built-in city fallback"),
    WeatherLocation("Nashville, TN", 36.1627, -86.7816, "Built-in city fallback"),
    WeatherLocation("Oklahoma City, OK", 35.4676, -97.5164, "Built-in city fallback"),
    WeatherLocation("Las Vegas, NV", 36.1699, -115.1398, "Built-in city fallback"),
    WeatherLocation("Portland, OR", 45.5152, -122.6784, "Built-in city fallback"),
    WeatherLocation("Detroit, MI", 42.3314, -83.0458, "Built-in city fallback"),
    WeatherLocation("Memphis, TN", 35.1495, -90.0490, "Built-in city fallback"),
    WeatherLocation("Louisville, KY", 38.2527, -85.7585, "Built-in city fallback"),
    WeatherLocation("Baltimore, MD", 39.2904, -76.6122, "Built-in city fallback"),
    WeatherLocation("Milwaukee, WI", 43.0389, -87.9065, "Built-in city fallback"),
    WeatherLocation("Albuquerque, NM", 35.0844, -106.6504, "Built-in city fallback"),
    WeatherLocation("Tucson, AZ", 32.2226, -110.9747, "Built-in city fallback"),
    WeatherLocation("Mesa, AZ", 33.4152, -111.8315, "Built-in city fallback"),
    WeatherLocation("Atlanta, GA", 33.7490, -84.3880, "Built-in city fallback"),
    WeatherLocation("Miami, FL", 25.7617, -80.1918, "Built-in city fallback"),
    WeatherLocation("Minneapolis, MN", 44.9778, -93.2650, "Built-in city fallback"),
    WeatherLocation("Tampa, FL", 27.9506, -82.4572, "Built-in city fallback"),
    WeatherLocation("Orlando, FL", 28.5383, -81.3792, "Built-in city fallback")
)

private fun weatherCodeText(code: Int?): String = when (code) {
    0 -> "Clear"
    1, 2 -> "Mostly clear"
    3 -> "Cloudy"
    45, 48 -> "Fog"
    51, 53, 55, 56, 57 -> "Drizzle"
    61, 63, 65, 66, 67 -> "Rain"
    71, 73, 75, 77 -> "Snow"
    80, 81, 82 -> "Rain showers"
    85, 86 -> "Snow showers"
    95, 96, 99 -> "Thunderstorms"
    else -> "Forecast unavailable"
}
