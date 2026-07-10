package com.pastcast.weather.ui

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pastcast.weather.data.FarmNote
import com.pastcast.weather.data.FarmPreferences
import com.pastcast.weather.data.WeatherRepository
import com.pastcast.weather.model.WeatherBundle
import com.pastcast.weather.model.WeatherLocation
import com.pastcast.weather.premium.PremiumManager
import com.pastcast.weather.reminder.DailyWeatherReminderScheduler
import com.pastcast.weather.reminder.ReminderPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.OffsetDateTime

class PastCastViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = WeatherRepository(application)
    private val premiumManager = PremiumManager(application)
    private var autoRefreshInFlight = false
    private var lastAutoRefreshMillis = 0L
    private val _state = MutableStateFlow(
        PastCastState(
            bundle = repository.loadCached(),
            savedLocations = repository.loadSavedLocations(),
            appOpenedAt = OffsetDateTime.now().toString(),
            dailyReminderEnabled = ReminderPreferences.isDailyReminderEnabled(application),
            dailyReminderHour = ReminderPreferences.dailyReminderHour(application),
            cropProfile = FarmPreferences.cropProfile(application),
            farmNotes = FarmPreferences.notes(application)
        )
    )
    val state: StateFlow<PastCastState> = _state

    init {
        premiumManager.refresh()
        refreshLoadedWeatherIfStale()
        viewModelScope.launch {
            premiumManager.isPremium.collect { premium ->
                _state.update { it.copy(isPremiumAdFree = premium) }
            }
        }
    }

    fun updateQuery(value: String) {
        _state.update { it.copy(query = value) }
    }

    fun markAppOpenedNow() {
        _state.update { it.copy(appOpenedAt = OffsetDateTime.now().toString()) }
    }

    fun renameLoadedLocation(name: String) {
        val bundle = state.value.bundle ?: return
        val cleanName = name.trim()
        if (cleanName.isBlank() || cleanName == bundle.location.name) return
        viewModelScope.launch {
            val renamedLocation = bundle.location.copy(name = cleanName)
            _state.update {
                it.copy(
                    bundle = it.bundle?.copy(location = renamedLocation),
                    savedLocations = it.savedLocations.map { saved ->
                        if (saved.latitude == bundle.location.latitude && saved.longitude == bundle.location.longitude) {
                            saved.copy(name = cleanName)
                        } else {
                            saved
                        }
                    }
                )
            }
            repository.renameCachedLocation(bundle.location, cleanName)?.let { renamedBundle ->
                _state.update { it.copy(bundle = renamedBundle, savedLocations = repository.loadSavedLocations()) }
            }
        }
    }

    fun search() {
        val query = state.value.query.trim()
        if (query.length < 2) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null, isError = false) }
            runCatching { repository.searchLocations(query) }
                .onSuccess { results -> _state.update { it.copy(results = results, loading = false, message = if (results.isEmpty()) "No U.S. locations found." else null) } }
                .onFailure { error -> _state.update { it.copy(loading = false, message = error.message ?: "Location search failed.", isError = true) } }
        }
    }

    fun loadLocation(location: WeatherLocation) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, message = "Loading ${location.name}...", isError = false) }
            runCatching { repository.loadWeather(location) }
                .onSuccess { result ->
                    _state.update {
                        it.copy(
                            bundle = result.bundle,
                            savedLocations = repository.loadSavedLocations(),
                            offline = result.offline,
                            screen = Screen.Dashboard,
                            loading = false,
                            message = result.message,
                            isError = false
                        )
                    }
                }
                .onFailure { error -> _state.update { it.copy(loading = false, message = error.message ?: "Weather loading failed.", isError = true) } }
        }
    }

    fun refreshLoadedWeatherIfStale(force: Boolean = false) {
        val bundle = state.value.bundle ?: return
        if (!force && !bundle.needsAutoRefresh()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastAutoRefreshMillis < AUTO_REFRESH_COOLDOWN_MILLIS) return
        if (autoRefreshInFlight) return

        autoRefreshInFlight = true
        lastAutoRefreshMillis = now
        viewModelScope.launch {
            runCatching { repository.loadWeather(bundle.location) }
                .onSuccess { result ->
                    _state.update {
                        it.copy(
                            bundle = result.bundle,
                            savedLocations = repository.loadSavedLocations(),
                            offline = result.offline,
                            message = if (result.offline) result.message else it.message,
                            isError = false
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            offline = true,
                            message = error.message ?: "Weather refresh failed.",
                            isError = true
                        )
                    }
                }
            autoRefreshInFlight = false
        }
    }

    fun open(screen: Screen) {
        _state.update { it.copy(screen = screen, message = null, isError = false) }
    }

    fun openHourly(day: String) {
        _state.update { it.copy(screen = Screen.Hourly, selectedDay = day) }
    }

    fun openHourlyFishing(day: String? = null) {
        _state.update { it.copy(screen = Screen.HourlyFishing, selectedDay = day) }
    }

    fun openHourlyForecast(day: String? = null) {
        _state.update { it.copy(screen = Screen.HourlyForecast, selectedDay = day) }
    }

    fun openOutdoorActivity(activityId: String) {
        _state.update { it.copy(screen = Screen.OutdoorActivityDetail, selectedDay = activityId) }
    }

    fun showMessage(message: String, isError: Boolean = false) {
        _state.update { it.copy(message = message, isError = isError) }
    }

    fun setDailyReminder(enabled: Boolean) {
        DailyWeatherReminderScheduler.setDailyReminder(getApplication(), enabled)
        _state.update {
            it.copy(
                dailyReminderEnabled = enabled,
                message = if (enabled) "Daily weather reminder is on for ${it.dailyReminderHour.reminderTimeLabel()}." else "Daily weather reminder is off.",
                isError = false
            )
        }
    }

    fun setDailyReminderHour(hour: Int) {
        ReminderPreferences.setDailyReminderHour(getApplication(), hour)
        if (state.value.dailyReminderEnabled) {
            DailyWeatherReminderScheduler.schedule(getApplication())
        }
        _state.update {
            it.copy(
                dailyReminderHour = hour.coerceIn(0, 23),
                message = "Daily reminder time set to ${hour.coerceIn(0, 23).reminderTimeLabel()}.",
                isError = false
            )
        }
    }

    fun setCropProfile(profile: String) {
        FarmPreferences.setCropProfile(getApplication(), profile)
        _state.update {
            it.copy(
                cropProfile = FarmPreferences.cropProfile(getApplication()),
                message = "Crop profile set to ${FarmPreferences.cropProfile(getApplication())}.",
                isError = false
            )
        }
    }

    fun updateFarmNoteDraft(value: String) {
        _state.update { it.copy(farmNoteDraft = value) }
    }

    fun addFarmNote() {
        val text = state.value.farmNoteDraft.trim()
        if (text.isBlank()) return
        FarmPreferences.addNote(getApplication(), text)
        _state.update {
            it.copy(
                farmNotes = FarmPreferences.notes(getApplication()),
                farmNoteDraft = "",
                message = "Farm note saved.",
                isError = false
            )
        }
    }

    fun removeFarmNote(note: FarmNote) {
        FarmPreferences.removeNote(getApplication(), note)
        _state.update {
            it.copy(
                farmNotes = FarmPreferences.notes(getApplication()),
                message = "Farm note removed.",
                isError = false
            )
        }
    }

    fun removeSavedLocation(location: WeatherLocation) {
        repository.removeLocation(location)
        _state.update {
            it.copy(
                savedLocations = repository.loadSavedLocations(),
                message = "Removed ${location.name}.",
                isError = false
            )
        }
    }

    fun refreshPremium() {
        premiumManager.refresh()
    }

    fun buyPremium(activity: Activity) {
        premiumManager.launchPremiumPurchase(activity, ::showMessage)
    }

    fun openLocations() {
        _state.update { it.copy(screen = Screen.Locations, savedLocations = repository.loadSavedLocations()) }
    }
}

data class PastCastState(
    val query: String = "",
    val results: List<WeatherLocation> = emptyList(),
    val savedLocations: List<WeatherLocation> = emptyList(),
    val bundle: WeatherBundle? = null,
    val appOpenedAt: String = OffsetDateTime.now().toString(),
    val screen: Screen = Screen.Dashboard,
    val selectedDay: String? = null,
    val loading: Boolean = false,
    val offline: Boolean = false,
    val dailyReminderEnabled: Boolean = false,
    val dailyReminderHour: Int = 7,
    val isPremiumAdFree: Boolean = false,
    val cropProfile: String = "General",
    val farmNoteDraft: String = "",
    val farmNotes: List<FarmNote> = emptyList(),
    val message: String? = null,
    val isError: Boolean = false
)

enum class Screen {
    Dashboard,
    Farm,
    Past,
    Hourly,
    Forecast,
    HourlyForecast,
    Fishing,
    HourlyFishing,
    OutdoorActivities,
    OutdoorActivityDetail,
    Alerts,
    Locations,
    Settings,
    Sources
}

private fun Int.reminderTimeLabel(): String {
    val hour = coerceIn(0, 23)
    val displayHour = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    return "$displayHour:00 ${if (hour < 12) "AM" else "PM"}"
}

private const val AUTO_REFRESH_COOLDOWN_MILLIS = 30 * 60 * 1000L

private fun WeatherBundle.needsAutoRefresh(): Boolean {
    val fetched = runCatching { OffsetDateTime.parse(fetchedAt) }.getOrNull() ?: return true
    val now = OffsetDateTime.now(fetched.offset)
    return fetched.toLocalDate() != LocalDate.now(fetched.offset) ||
        Duration.between(fetched, now) >= Duration.ofMinutes(30)
}
