package com.pastcast.weather.data

import android.content.Context
import com.pastcast.weather.model.WeatherBundle
import com.pastcast.weather.model.WeatherLocation
import com.pastcast.weather.model.AlertType
import com.pastcast.weather.model.ForecastPeriod
import com.pastcast.weather.model.HourlyForecast
import com.pastcast.weather.model.HourlyWeather
import com.pastcast.weather.model.MarineForecast
import com.pastcast.weather.model.SpcOutlook
import com.pastcast.weather.model.WeatherAlert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class WeatherRepository(
    context: Context,
    private val api: WeatherApiService = WeatherApiService()
) {
    private val prefs = context.getSharedPreferences("pastcast-cache", Context.MODE_PRIVATE)

    suspend fun searchLocations(query: String): List<WeatherLocation> = api.searchLocations(query)

    fun loadSavedLocations(): List<WeatherLocation> {
        val json = prefs.getString("locations", null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) {
                val item = array.getJSONObject(it)
                WeatherLocation(
                    name = item.getString("name").normalizedLocationName(),
                    latitude = item.getDouble("latitude"),
                    longitude = item.getDouble("longitude"),
                    source = item.optString("source", "Saved")
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun loadWeather(location: WeatherLocation): LoadResult {
        return try {
            val bundle = api.loadWeather(location)
            saveLocation(location)
            save(bundle)
            LoadResult(bundle, offline = false)
        } catch (error: Exception) {
            val cached = loadCached()
            if (cached != null) LoadResult(cached, offline = true, message = error.message)
            else throw error
        }
    }

    fun loadCached(): WeatherBundle? {
        val json = prefs.getString("bundle", null) ?: return null
        return runCatching { BundleJson.decode(JSONObject(json)) }.getOrNull()
    }

    suspend fun renameCachedLocation(location: WeatherLocation, name: String): WeatherBundle? {
        val cleanName = name.normalizedLocationName()
        if (cleanName.isBlank()) return loadCached()
        val renamedLocation = location.copy(name = cleanName)
        val renamedBundle = loadCached()
            ?.takeIf { it.location.sameCoordinates(location) }
            ?.copy(location = renamedLocation)
        if (renamedBundle != null) save(renamedBundle)

        val locations = loadSavedLocations().map {
            if (it.sameCoordinates(location)) it.copy(name = cleanName) else it
        }
        saveLocations(locations)
        return renamedBundle
    }

    private suspend fun save(bundle: WeatherBundle) = withContext(Dispatchers.IO) {
        prefs.edit().putString("bundle", BundleJson.encode(bundle).toString()).apply()
    }

    fun saveLocation(location: WeatherLocation) {
        val locations = (loadSavedLocations().filterNot {
            it.name == location.name || (it.latitude == location.latitude && it.longitude == location.longitude)
        } + location).takeLast(12)
        saveLocations(locations)
    }

    fun removeLocation(location: WeatherLocation) {
        val locations = loadSavedLocations().filterNot {
            it.name == location.name || (it.latitude == location.latitude && it.longitude == location.longitude)
        }
        saveLocations(locations)
    }

    private fun saveLocations(locations: List<WeatherLocation>) {
        val json = JSONArray(locations.map {
            JSONObject()
                .put("name", it.name)
                .put("latitude", it.latitude)
                .put("longitude", it.longitude)
                .put("source", it.source)
        })
        prefs.edit().putString("locations", json.toString()).apply()
    }
}

data class LoadResult(
    val bundle: WeatherBundle,
    val offline: Boolean,
    val message: String? = null
)

object BundleJson {
    fun encode(bundle: WeatherBundle): JSONObject = JSONObject().apply {
        put("location", JSONObject().put("name", bundle.location.name).put("latitude", bundle.location.latitude).put("longitude", bundle.location.longitude).put("source", bundle.location.source))
        put("fetchedAt", bundle.fetchedAt)
        put("sources", JSONArray(bundle.sources))
        put("hourly", JSONArray(bundle.hourly.map { JSONObject().put("time", it.time).put("temperature", it.temperature).put("humidity", it.humidity).put("precipitation", it.precipitation).put("windSpeed", it.windSpeed).put("pressure", it.pressure).put("source", it.source) }))
        put("forecast", JSONArray(bundle.forecast.map { JSONObject().put("name", it.name).put("startTime", it.startTime).put("endTime", it.endTime).put("temperature", it.temperature).put("unit", it.unit).put("windSpeed", it.windSpeed).put("windDirection", it.windDirection).put("shortForecast", it.shortForecast).put("detailedForecast", it.detailedForecast).put("isDaytime", it.isDaytime).put("uvIndex", it.uvIndex).put("airQualityIndex", it.airQualityIndex).put("sunrise", it.sunrise).put("sunset", it.sunset).put("moonPhase", it.moonPhase) }))
        put("hourlyForecast", JSONArray(bundle.hourlyForecast.map { JSONObject().put("startTime", it.startTime).put("endTime", it.endTime).put("temperature", it.temperature).put("unit", it.unit).put("windSpeed", it.windSpeed).put("windDirection", it.windDirection).put("shortForecast", it.shortForecast).put("probabilityOfPrecipitation", it.probabilityOfPrecipitation).put("relativeHumidity", it.relativeHumidity).put("pressure", it.pressure).put("uvIndex", it.uvIndex).put("airQualityIndex", it.airQualityIndex).put("isDaylight", it.isDaylight) }))
        put("marineForecast", JSONArray(bundle.marineForecast.map { JSONObject().put("time", it.time).put("waveHeight", it.waveHeight).put("waveDirection", it.waveDirection).put("wavePeriod", it.wavePeriod).put("swellHeight", it.swellHeight).put("swellDirection", it.swellDirection).put("swellPeriod", it.swellPeriod).put("tideHeight", it.tideHeight).put("waterTemperature", it.waterTemperature) }))
        put("alerts", JSONArray(bundle.alerts.map { JSONObject().put("id", it.id).put("event", it.event).put("headline", it.headline).put("severity", it.severity).put("urgency", it.urgency).put("certainty", it.certainty).put("area", it.area).put("effective", it.effective).put("ends", it.ends).put("instruction", it.instruction).put("description", it.description).put("type", it.type.name) }))
        put("spcOutlooks", JSONArray(bundle.spcOutlooks.map { JSONObject().put("day", it.day).put("headline", it.headline).put("riskCategory", it.riskCategory).put("summary", it.summary).put("validPeriod", it.validPeriod).put("issued", it.issued).put("url", it.url) }))
    }

    fun decode(json: JSONObject): WeatherBundle {
        val locationJson = json.getJSONObject("location")
        val location = WeatherLocation(
            name = locationJson.getString("name").normalizedLocationName(),
            latitude = locationJson.getDouble("latitude"),
            longitude = locationJson.getDouble("longitude"),
            source = locationJson.optString("source", "Cache")
        )
        val hourly = json.getJSONArray("hourly").let { array ->
            List(array.length()) {
                val item = array.getJSONObject(it)
                HourlyWeather(
                    time = item.getString("time"),
                    temperature = item.optNullableDouble("temperature"),
                    humidity = item.optNullableDouble("humidity"),
                    precipitation = item.optNullableDouble("precipitation"),
                    windSpeed = item.optNullableDouble("windSpeed"),
                    pressure = item.optNullableDouble("pressure"),
                    source = item.optString("source")
                )
            }
        }
        val forecast = json.optJSONArray("forecast")?.let { array ->
            List(array.length()) {
                val item = array.getJSONObject(it)
                ForecastPeriod(
                    name = item.optString("name"),
                    startTime = item.nullableString("startTime"),
                    endTime = item.nullableString("endTime"),
                    temperature = item.optNullableInt("temperature"),
                    unit = item.optString("unit", "F"),
                    windSpeed = item.nullableString("windSpeed"),
                    windDirection = item.nullableString("windDirection"),
                    shortForecast = item.optString("shortForecast", "Forecast unavailable"),
                    detailedForecast = item.nullableString("detailedForecast"),
                    isDaytime = item.optBoolean("isDaytime", true),
                    uvIndex = item.optNullableDouble("uvIndex"),
                    airQualityIndex = item.optNullableInt("airQualityIndex"),
                    sunrise = item.nullableString("sunrise"),
                    sunset = item.nullableString("sunset"),
                    moonPhase = item.optNullableDouble("moonPhase")
                )
            }
        } ?: emptyList()
        val alerts = json.optJSONArray("alerts")?.let { array ->
            List(array.length()) {
                val item = array.getJSONObject(it)
                WeatherAlert(
                    id = item.optString("id"),
                    event = item.optString("event", "Weather alert"),
                    headline = item.optString("headline", item.optString("event", "Weather alert")),
                    severity = item.optString("severity", "Unknown"),
                    urgency = item.optString("urgency", "Unknown"),
                    certainty = item.optString("certainty", "Unknown"),
                    area = item.optString("area", "Affected area unavailable"),
                    effective = item.nullableString("effective"),
                    ends = item.nullableString("ends"),
                    instruction = item.optString("instruction", "Follow guidance from local officials and the National Weather Service."),
                    description = item.optString("description", ""),
                    type = runCatching { AlertType.valueOf(item.optString("type")) }.getOrDefault(AlertType.Advisory)
                )
            }
        } ?: emptyList()
        val hourlyForecast = json.optJSONArray("hourlyForecast")?.let { array ->
            List(array.length()) {
                val item = array.getJSONObject(it)
                HourlyForecast(
                    startTime = item.optString("startTime"),
                    endTime = item.nullableString("endTime"),
                    temperature = item.optNullableInt("temperature"),
                    unit = item.optString("unit", "F"),
                    windSpeed = item.nullableString("windSpeed"),
                    windDirection = item.nullableString("windDirection"),
                    shortForecast = item.optString("shortForecast", "Forecast unavailable"),
                    probabilityOfPrecipitation = item.optNullableInt("probabilityOfPrecipitation"),
                    relativeHumidity = item.optNullableInt("relativeHumidity"),
                    pressure = item.optNullableDouble("pressure"),
                    uvIndex = item.optNullableDouble("uvIndex"),
                    airQualityIndex = item.optNullableInt("airQualityIndex"),
                    isDaylight = if (!item.has("isDaylight") || item.isNull("isDaylight")) null else item.optBoolean("isDaylight")
                )
            }
        } ?: emptyList()
        val spcOutlooks = json.optJSONArray("spcOutlooks")?.let { array ->
            List(array.length()) {
                val item = array.getJSONObject(it)
                SpcOutlook(
                    day = item.optString("day"),
                    headline = item.optString("headline"),
                    riskCategory = item.optString("riskCategory", "Unavailable"),
                    summary = item.optString("summary"),
                    validPeriod = item.nullableString("validPeriod"),
                    issued = item.nullableString("issued"),
                    url = item.optString("url")
                )
            }
        } ?: emptyList()
        val marineForecast = json.optJSONArray("marineForecast")?.let { array ->
            List(array.length()) {
                val item = array.getJSONObject(it)
                MarineForecast(
                    time = item.optString("time"),
                    waveHeight = item.optNullableDouble("waveHeight"),
                    waveDirection = item.optNullableDouble("waveDirection"),
                    wavePeriod = item.optNullableDouble("wavePeriod"),
                    swellHeight = item.optNullableDouble("swellHeight"),
                    swellDirection = item.optNullableDouble("swellDirection"),
                    swellPeriod = item.optNullableDouble("swellPeriod"),
                    tideHeight = item.optNullableDouble("tideHeight"),
                    waterTemperature = item.optNullableDouble("waterTemperature")
                )
            }
        } ?: emptyList()
        val daily = WeatherCalculations.dailySummaries(hourly)
        return WeatherBundle(
            location = location,
            hourly = hourly,
            daily = daily,
            forecast = forecast,
            hourlyForecast = hourlyForecast,
            alerts = alerts,
            summary = WeatherCalculations.weekSummary(daily),
            todayChange = WeatherCalculations.todayVsYesterday(daily),
            fetchedAt = json.optString("fetchedAt"),
            sources = json.optJSONArray("sources")?.let { array -> List(array.length()) { array.optString(it) } }
                ?: listOf("National Weather Service", "NOAA Storm Prediction Center", "Open-Meteo Historical Weather API", "Open-Meteo Forecast API", "Open-Meteo Air Quality API", "Open-Meteo Marine Weather API", "U.S. Census Geocoder", "ZIP lookup"),
            spcOutlooks = spcOutlooks,
            marineForecast = marineForecast
        )
    }

    private fun JSONObject.optNullableDouble(name: String): Double? = if (!has(name) || isNull(name)) null else optDouble(name)
    private fun JSONObject.optNullableInt(name: String): Int? = if (!has(name) || isNull(name)) null else optInt(name)
    private fun JSONObject.nullableString(name: String): String? = optString(name).takeIf { it.isNotBlank() && it != "null" }
}

private fun String.normalizedLocationName(): String =
    if (equals("Current GPS location", ignoreCase = true)) "Current location" else this

private fun WeatherLocation.sameCoordinates(other: WeatherLocation): Boolean =
    latitude == other.latitude && longitude == other.longitude
