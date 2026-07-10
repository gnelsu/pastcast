package com.pastcast.weather

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.applovin.mediation.MaxAd
import com.applovin.mediation.MaxAdListener
import com.applovin.mediation.MaxError
import com.applovin.mediation.ads.MaxAppOpenAd
import com.applovin.mediation.nativeAds.MaxNativeAdListener
import com.applovin.mediation.nativeAds.MaxNativeAdLoader
import com.applovin.mediation.nativeAds.MaxNativeAdView
import com.applovin.mediation.nativeAds.MaxNativeAdViewBinder
import com.applovin.sdk.AppLovinMediationProvider
import com.applovin.sdk.AppLovinSdk
import com.applovin.sdk.AppLovinSdkInitializationConfiguration
import com.pastcast.weather.data.FarmNote
import com.pastcast.weather.data.FarmPreferences
import com.pastcast.weather.data.WeatherCalculations
import com.pastcast.weather.model.AlertType
import com.pastcast.weather.model.DailyWeatherSummary
import com.pastcast.weather.model.FishingScore
import com.pastcast.weather.model.ForecastPeriod
import com.pastcast.weather.model.HourlyForecast
import com.pastcast.weather.model.HourlyWeather
import com.pastcast.weather.model.MarineForecast
import com.pastcast.weather.model.SpcOutlook
import com.pastcast.weather.model.WeatherAlert
import com.pastcast.weather.model.WeatherBundle
import com.pastcast.weather.model.WeatherLocation
import com.pastcast.weather.ui.PastCastViewModel
import com.pastcast.weather.ui.Screen
import com.weather.advisories.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt

private val LocalAdFree = staticCompositionLocalOf { false }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLovinMax.initialize(this)
        setContent { PastCastApp() }
    }
}

@Composable
fun PastCastApp(viewModel: PastCastViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, state.bundle, state.isPremiumAdFree) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.markAppOpenedNow()
                    viewModel.refreshPremium()
                    if (state.bundle != null) {
                        viewModel.open(Screen.Dashboard)
                        state.bundle?.location?.let { location ->
                            if (location.source == "Device location" || location.name.startsWith("Current", ignoreCase = true)) {
                                viewModel.renameLoadedLocation(currentLocationName(context, location.latitude, location.longitude))
                            }
                        }
                        viewModel.refreshLoadedWeatherIfStale()
                    }
                    if (!state.isPremiumAdFree) {
                        context.findActivity()?.let { AppLovinMax.showAppOpenAdIfReturning(it) }
                    }
                }
                Lifecycle.Event.ON_STOP -> AppLovinMax.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    PastCastTheme {
        CompositionLocalProvider(LocalAdFree provides state.isPremiumAdFree) {
            Scaffold(
            bottomBar = {
                if (state.bundle != null) BottomNav(state.screen, viewModel::open)
            }
        ) { padding ->
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Palette.Background)
                    .padding(padding),
                color = Palette.Background
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { TopBar(state.bundle?.location?.name ?: "Find a U.S. location", state.appOpenedAt.openedAtLabel()) { viewModel.open(Screen.Settings) } }
                    if (state.message != null) item { Notice(state.message ?: "", isError = state.isError) }
                    if (state.offline) item { Notice("Showing saved weather while services are unavailable.") }
                    when {
                        state.bundle == null -> item { HomeScreen(null, state.query, state.results, state.savedLocations, state.loading, viewModel::updateQuery, viewModel::search, viewModel::loadLocation, viewModel::showMessage, viewModel::removeSavedLocation) }
                        state.screen == Screen.Dashboard -> item { DashboardScreen(state.bundle!!, state.cropProfile, viewModel::open) }
                        state.screen == Screen.Farm -> item {
                            FarmDashboardScreen(
                                state.bundle!!,
                                state.cropProfile,
                                state.farmNoteDraft,
                                state.farmNotes,
                                viewModel::open,
                                viewModel::openHourlyForecast,
                                viewModel::setCropProfile,
                                viewModel::updateFarmNoteDraft,
                                viewModel::addFarmNote,
                                viewModel::removeFarmNote
                            )
                        }
                        state.screen == Screen.Past -> item { PastDaysScreen(state.bundle!!.daily) { viewModel.openHourly(it) } }
                        state.screen == Screen.Hourly -> item { HourlyHistoryScreen(state.bundle!!.hourly, state.selectedDay) }
                        state.screen == Screen.Forecast -> item { ForecastScreen(state.bundle!!.forecast, state.bundle!!.hourlyForecast, viewModel::open, viewModel::openHourlyFishing, viewModel::openHourlyForecast) }
                        state.screen == Screen.HourlyForecast -> item { HourlyForecastScreen(state.bundle!!.hourlyForecast, state.selectedDay) }
                        state.screen == Screen.Fishing -> item { FishingForecastScreen(state.bundle!!, viewModel::openHourlyFishing) }
                        state.screen == Screen.HourlyFishing -> item { HourlyFishingForecastScreen(state.bundle!!, state.selectedDay) }
                        state.screen == Screen.OutdoorActivities -> item { OutdoorActivitiesScreen(state.bundle!!, viewModel::openOutdoorActivity) }
                        state.screen == Screen.OutdoorActivityDetail -> item { OutdoorActivityDetailScreen(state.bundle!!, state.selectedDay, viewModel::open, viewModel::openHourlyFishing) }
                        state.screen == Screen.Alerts -> item { AlertsScreen(state.bundle!!) }
                        state.screen == Screen.Locations -> item { LocationsScreen(state.bundle?.location, state.savedLocations, state.query, state.results, state.loading, viewModel::updateQuery, viewModel::search, viewModel::loadLocation, viewModel::showMessage, viewModel::removeSavedLocation) }
                        state.screen == Screen.Settings -> item { SettingsScreen(viewModel::open, state.dailyReminderEnabled, state.dailyReminderHour, state.isPremiumAdFree, state.cropProfile, viewModel::setDailyReminder, viewModel::setDailyReminderHour, viewModel::setCropProfile, viewModel::buyPremium, viewModel::refreshPremium, viewModel::showMessage) }
                        state.screen == Screen.Sources -> item { SourcesScreen() }
                    }
                    item { Spacer(Modifier.height(18.dp)) }
                }
            }
            }
        }
    }
}

@Composable
private fun PastCastTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = androidx.compose.material3.lightColorScheme(
            primary = Palette.History,
            secondary = Palette.Forecast,
            background = Palette.Background,
            surface = Palette.Surface,
            error = Palette.Warning
        ),
        content = content
    )
}

@Composable
private fun TopBar(title: String, openedAt: String, onSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("FarmerCast", color = Palette.History, fontWeight = FontWeight.Black)
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(openedAt, color = Palette.Muted, fontSize = 13.sp)
        }
        IconTile(Icons.Outlined.Settings, onSettings)
    }
}

@Composable
private fun HomeScreen(
    selectedLocation: WeatherLocation?,
    query: String,
    results: List<WeatherLocation>,
    savedLocations: List<WeatherLocation>,
    loading: Boolean,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onLocation: (WeatherLocation) -> Unit,
    onMessage: (String, Boolean) -> Unit,
    onRemoveSavedLocation: ((WeatherLocation) -> Unit)? = null
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.any { it }) loadGpsLocation(context, onLocation, onMessage)
        else onMessage("Location permission was not granted. Search manually instead.", true)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SoftCard {
            Icon(Icons.Outlined.History, contentDescription = null, tint = Palette.History, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(14.dp))
            Text("Weather history, finally up front.", fontSize = 24.sp, fontWeight = FontWeight.Black)
            Text(
                selectedLocation?.let { "Current location: ${it.name}" }
                    ?: "Search by city, address, or ZIP code. FarmerCast combines the last 7 days, active NWS alerts, and the next 7 days forecast.",
                color = Palette.Muted,
                lineHeight = 21.sp
            )
        }
        if (savedLocations.isNotEmpty()) {
            SoftCard {
                Label("Saved locations")
                val savedToShow = if (onRemoveSavedLocation == null) savedLocations.takeLast(3) else savedLocations
                savedToShow.reversed().forEach { location ->
                    ResultRow(location, onClick = { onLocation(location) }, onRemove = onRemoveSavedLocation?.let { remove -> { remove(location) } })
                }
            }
        }
        if (results.isNotEmpty()) {
            Label("Search results")
            results.forEach { location ->
                ResultRow(location, onClick = { onLocation(location) })
            }
        }
        NativeAdSlot(AdPlacements.home())
        SoftCard(Modifier.imePadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                label = { Text("U.S. city, ZIP, or address") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (!loading && query.trim().length > 1) onSearch()
                })
            )
            Spacer(Modifier.height(10.dp))
            Button(onClick = onSearch, enabled = !loading && query.trim().length > 1, modifier = Modifier.fillMaxWidth()) {
                Text(if (loading) "Searching" else "Search")
            }
            TextButton(
                onClick = {
                    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (fine || coarse) loadGpsLocation(context, onLocation, onMessage)
                    else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Place, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Use current location")
            }
        }
    }
}

@Composable
private fun LocationsScreen(
    selectedLocation: WeatherLocation?,
    savedLocations: List<WeatherLocation>,
    query: String,
    results: List<WeatherLocation>,
    loading: Boolean,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onLocation: (WeatherLocation) -> Unit,
    onMessage: (String, Boolean) -> Unit,
    onRemoveSavedLocation: (WeatherLocation) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle("Locations", "Add and choose U.S. locations.")
        selectedLocation?.let {
            SoftCard(borderColor = Palette.History) {
                Label("Selected location")
                Text(it.name, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text("${it.latitude}, ${it.longitude}", color = Palette.Muted)
            }
        }
        HomeScreen(selectedLocation, query, results, savedLocations, loading, onQuery, onSearch, onLocation, onMessage, onRemoveSavedLocation)
    }
}

@Composable
private fun DashboardScreen(bundle: WeatherBundle, cropProfile: String, open: (Screen) -> Unit) {
    val current = bundle.hourly.lastOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle("Home", "Choose the forecast workspace you need.")
        HomeHubCard("Farm Dashboard", "Frost, rain, spray windows, irrigation, soil/weather history, and farm alerts.", Palette.History, onClick = { open(Screen.Farm) })
        HomeHubCard("Forecast", "Daily and hourly weather with rain, wind, humidity, UV, AQI, and sun details.", Palette.Forecast, onClick = { open(Screen.Forecast) })
        HomeHubCard("Alerts", "Active NWS alerts and SPC severe-weather outlooks.", Palette.Warning, onClick = { open(Screen.Alerts) })
        HomeHubCard("Past Weather", "Recent daily and hourly weather history for comparison and planning.", Palette.Watch, onClick = { open(Screen.Past) })
        HomeHubCard("Outdoor Activities", "Fishing, hunting, hiking, camping, boating, events, running/walking, biking, surfing, beach, and games.", Palette.History, onClick = { open(Screen.OutdoorActivities) })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftCard(Modifier.weight(1f)) {
                Label("Current condition")
                Text("${current?.temperature?.round() ?: "--"}°", fontSize = 54.sp, fontWeight = FontWeight.Black)
                Text("${current?.humidity?.round() ?: "--"}% humidity · ${current?.windSpeed?.round() ?: "--"} mph wind", color = Palette.Muted)
            }
            SoftCard(Modifier.weight(1f)) {
                Label("What changed today?")
                Text(bundle.todayChange, color = Palette.Muted, lineHeight = 21.sp)
            }
        }
        AlertStrip(bundle.alerts.firstOrNull()) { open(Screen.Alerts) }
        SpcOutlookCard(bundle.spcOutlooks)
        WorkWindowPreview(bundle, cropProfile) { open(Screen.Farm) }
        FarmDashboardPreview(bundle) { open(Screen.Farm) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("7-day high", "${bundle.summary.high?.round() ?: "--"}°", Palette.HistorySoft, Modifier.weight(1f))
            Stat("7-day low", "${bundle.summary.low?.round() ?: "--"}°", Palette.HistorySoft, Modifier.weight(1f))
            Stat("Rain total", "${bundle.summary.precipitation} in", Palette.ForecastSoft, Modifier.weight(1f))
            Stat("Top wind", "${bundle.summary.strongestWind?.round() ?: "--"} mph", Palette.ForecastSoft, Modifier.weight(1f))
        }
        NativeAdSlot(AdPlacements.homeSummary())
        SectionHeader("Next 7 Days", "Open") { open(Screen.Forecast) }
        ForecastStrip(bundle.forecast.take(7))
        SectionHeader("Outdoor Activities", "Open") { open(Screen.OutdoorActivities) }
        OutdoorActivitiesPreview(bundle) { open(Screen.OutdoorActivities) }
        SectionHeader("Most important weather events", "Past 7 Days") { open(Screen.Past) }
        WeatherEventsCard(bundle.summary.notableEvents)
    }
}

@Composable
private fun HomeHubCard(title: String, body: String, color: Color, onClick: () -> Unit) = SoftCard(
    modifier = Modifier.clickable(onClick = onClick),
    borderColor = color
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Black, fontSize = 18.sp)
            Text(body, color = Palette.Muted, lineHeight = 19.sp)
        }
        Text("Open", color = color, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun FarmDashboardScreen(
    bundle: WeatherBundle,
    cropProfile: String,
    noteDraft: String,
    notes: List<FarmNote>,
    open: (Screen) -> Unit,
    openHourlyForecast: (String?) -> Unit,
    onCropProfile: (String) -> Unit,
    onNoteDraft: (String) -> Unit,
    onAddNote: () -> Unit,
    onRemoveNote: (FarmNote) -> Unit
) {
    val context = LocalContext.current
    val farm = bundle.farmDashboard(cropProfile)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Farm Risk Dashboard", "Frost, field work, spray, irrigation, livestock, and harvest guidance.")
        FarmCoverageCard()
        CropProfileCard(cropProfile, onCropProfile)
        SoftCard(borderColor = farm.color) {
            Label("Today's farm score")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(farm.rating, color = farm.color, fontSize = 32.sp, fontWeight = FontWeight.Black)
                    Text(farm.summary, color = Palette.Muted, lineHeight = 20.sp)
                }
                Text("${farm.score}", color = farm.color, fontSize = 42.sp, fontWeight = FontWeight.Black)
            }
        }
        SoftCard(borderColor = Palette.Forecast) {
            Label("Best actions")
            farm.actions.forEach { Text(it, modifier = Modifier.padding(vertical = 3.dp), lineHeight = 20.sp) }
        }
        Button(onClick = { shareFarmReport(context, bundle, farm, cropProfile, notes) }, modifier = Modifier.fillMaxWidth()) {
            Text("Share weekly farm report")
        }
        NativeAdSlot(AdPlacements.farmRisk("summary"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Frost", farm.frost.value, farm.frost.color, Modifier.weight(1f))
            Stat("Spray", farm.spray.value, farm.spray.color, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Rain 24h", farm.rain.value, farm.rain.color, Modifier.weight(1f))
            Stat("Heat", farm.heat.value, farm.heat.color, Modifier.weight(1f))
        }
        FieldWorkWindowsCard(bundle, cropProfile)
        FarmMetricCard("Frost / Freeze Risk", farm.frost, onClick = { openHourlyForecast(null) })
        FarmMetricCard("Rainfall & Field Work Window", farm.rain)
        FarmMetricCard("Soil Moisture / Soil Temperature", farm.soil)
        FarmMetricCard("Irrigation / ET Need", farm.irrigation)
        FarmMetricCard("Growing Degree Days", farm.gdd)
        NativeAdSlot(AdPlacements.farmRisk("field_work"))
        FarmMetricCard("Wind & Spray Conditions", farm.spray, onClick = { openHourlyForecast(null) })
        FarmMetricCard("Heat Stress", farm.heat)
        FarmMetricCard("Severe Weather Farm Impact", farm.severe, onClick = { open(Screen.Alerts) })
        SpcFarmDetailCard(bundle.spcOutlooks)
        NativeAdSlot(AdPlacements.farmRisk("risk_alerts"))
        FarmMetricCard("Drought Status", farm.drought)
        FarmMetricCard("Fire Weather / Burn Risk", farm.fire)
        FarmMetricCard("Disease Pressure", farm.disease)
        FarmMetricCard("Pest Pressure", farm.pest)
        FarmMetricCard("Harvest & Drying Conditions", farm.harvest)
        NativeAdSlot(AdPlacements.farmRisk("crop_health"))
        FarmMetricCard("Air Quality / Smoke", farm.airQuality)
        FarmMetricCard("Sunlight / Solar Radiation", farm.solar)
        FarmNotesCard(noteDraft, notes, onNoteDraft, onAddNote, onRemoveNote)
    }
}

@Composable
private fun FarmCoverageCard() = SoftCard(borderColor = Palette.History) {
    Label("Farm-specific forecast coverage")
    Text(
        "Frost/freeze risk, rain chance and rainfall, wind and spray guidance, heat stress, humidity, severe alerts, past weather, 7-day forecast, irrigation planning, drying windows, fire weather, disease pressure, pest pressure, harvest drying, air quality, and sunlight estimates.",
        color = Palette.Muted,
        lineHeight = 20.sp
    )
}

@Composable
private fun SpcOutlookCard(outlooks: List<SpcOutlook>) {
    val uriHandler = LocalUriHandler.current
    SoftCard(borderColor = Palette.Warning) {
        Label("Storm Prediction Center")
        if (outlooks.isEmpty()) {
            Text("SPC convective outlook is unavailable right now.", color = Palette.Muted)
            TextButton(onClick = { uriHandler.openUri("https://www.spc.noaa.gov/products/outlook/") }) {
                Text("Open SPC outlooks")
            }
            return@SoftCard
        }
        outlooks.take(3).forEach { outlook ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${outlook.day}: ${outlook.riskCategory.titleCaseRisk()}", fontWeight = FontWeight.Black, color = outlook.riskColor())
                    Text(outlook.summary, color = Palette.Muted, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    outlook.validPeriod?.let { Text(it, color = Palette.Muted, fontSize = 12.sp) }
                }
                TextButton(onClick = { uriHandler.openUri(outlook.url) }) { Text("Open") }
            }
        }
        Text(
            "National SPC outlook, not a point-specific warning. Use active NWS alerts for immediate local action.",
            color = Palette.Muted,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun SpcFarmDetailCard(outlooks: List<SpcOutlook>) {
    val uriHandler = LocalUriHandler.current
    val highest = outlooks.maxByOrNull { it.riskScore() }
    SoftCard(borderColor = highest?.riskColor() ?: Palette.Line) {
        Label("SPC severe storm outlook detail")
        if (highest == null) {
            Text("SPC Day 1-3 outlook details are unavailable right now.", color = Palette.Muted)
            return@SoftCard
        }
        Text("${highest.day}: ${highest.riskCategory.titleCaseRisk()}", color = highest.riskColor(), fontSize = 22.sp, fontWeight = FontWeight.Black)
        Text(highest.summary, color = Palette.Muted, lineHeight = 20.sp)
        highest.issued?.let { Text(it, color = Palette.Muted, fontSize = 12.sp) }
        highest.validPeriod?.let { Text(it, color = Palette.Muted, fontSize = 12.sp) }
        Text("Farm planning: secure loose equipment, irrigation, covers, livestock, and chemical applications when SPC risk is elevated. Confirm with local NWS watches and warnings before acting.", color = Palette.Muted, lineHeight = 20.sp)
        outlooks.take(3).forEach { outlook ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${outlook.day} ${outlook.riskCategory.titleCaseRisk()}", color = outlook.riskColor(), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { uriHandler.openUri(outlook.url) }) { Text("Open") }
            }
        }
    }
}

@Composable
private fun CropProfileCard(selected: String, onCropProfile: (String) -> Unit) {
    SoftCard {
        Label("Crop profile")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(FarmPreferences.cropProfiles) { profile ->
                TextButton(onClick = { onCropProfile(profile) }) {
                    Text(
                        profile,
                        color = if (profile == selected) Palette.History else Palette.Muted,
                        fontWeight = if (profile == selected) FontWeight.Black else FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkWindowPreview(bundle: WeatherBundle, cropProfile: String, onOpenFarm: () -> Unit) {
    val windows = bundle.workWindows(cropProfile)
    SoftCard(borderColor = Palette.History) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Best field work windows")
                Text(windows.firstOrNull()?.let { "${it.label} - ${it.rating}" } ?: "No hourly forecast windows available", fontWeight = FontWeight.Black)
                Text(windows.firstOrNull()?.reasons?.joinToString(" · ") ?: "Open Farm Risk for ranked work windows.", color = Palette.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Button(onClick = onOpenFarm) { Text("Open") }
        }
    }
}

@Composable
private fun FieldWorkWindowsCard(bundle: WeatherBundle, cropProfile: String) {
    val windows = bundle.workWindows(cropProfile)
    SoftCard(borderColor = Palette.History) {
        Label("Best field work windows")
        if (windows.isEmpty()) {
            Text("Hourly forecast data is needed to rank field work windows.", color = Palette.Muted)
            return@SoftCard
        }
        windows.take(8).forEach { window ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(window.label, fontWeight = FontWeight.Black)
                    Text(window.reasons.joinToString(" · "), color = Palette.Muted, lineHeight = 18.sp)
                }
                Text("${window.score}", color = window.score.workWindowColor(), fontSize = 22.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

@Composable
private fun FarmNotesCard(
    noteDraft: String,
    notes: List<FarmNote>,
    onNoteDraft: (String) -> Unit,
    onAddNote: () -> Unit,
    onRemoveNote: (FarmNote) -> Unit
) {
    SoftCard {
        Label("Farm notes")
        OutlinedTextField(
            value = noteDraft,
            onValueChange = onNoteDraft,
            label = { Text("Add note") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 3
        )
        Button(onClick = onAddNote, enabled = noteDraft.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Save note")
        }
        notes.takeLast(5).reversed().forEach { note ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(note.date, fontWeight = FontWeight.Bold)
                    Text(note.text, color = Palette.Muted, lineHeight = 18.sp)
                }
                TextButton(onClick = { onRemoveNote(note) }) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun FarmDashboardPreview(bundle: WeatherBundle, onClick: () -> Unit) {
    val farm = bundle.farmDashboard()
    SoftCard(Modifier.clickable(onClick = onClick), borderColor = farm.color) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .background(farm.color.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.GridView, contentDescription = null, tint = farm.color, modifier = Modifier.size(30.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Farm Risk Dashboard", fontWeight = FontWeight.Black, fontSize = 18.sp)
                Text("${farm.rating} - ${farm.summary}", color = Palette.Muted, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Open dashboard", color = Palette.History, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${farm.score}", color = farm.color, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text("Score", color = Palette.Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun FarmMetricCard(title: String, metric: FarmMetric, onClick: (() -> Unit)? = null) = SoftCard(
    modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
    borderColor = metric.color
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Black)
            Text(metric.value, color = metric.color, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Text(metric.detail, color = Palette.Muted, lineHeight = 19.sp)
        }
        Text(metric.status, color = metric.color, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun PastDaysScreen(daily: List<DailyWeatherSummary>, openDay: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Past 7 Days", "Daily summaries from hourly historical data.")
        daily.forEachIndexed { index, day ->
            SoftCard(Modifier.clickable { openDay(day.date) }) {
                Text(WeatherCalculations.formatDay(day.date), fontWeight = FontWeight.Bold)
                Text("${day.high?.round() ?: "--"}° / ${day.low?.round() ?: "--"}°", fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("${day.totalPrecipitation} in rain · ${day.maxWind?.round() ?: "--"} mph wind", color = Palette.Muted)
                Text(day.events.joinToString(", "), color = Palette.History, fontWeight = FontWeight.Bold)
            }
            if ((index + 1) % 3 == 0 && index != daily.lastIndex) {
                NativeAdSlot(AdPlacements.pastDates(index + 1))
            }
        }
    }
}

@Composable
private fun HourlyHistoryScreen(hourly: List<HourlyWeather>, selectedDay: String?) {
    val day = selectedDay ?: hourly.lastOrNull()?.time?.take(10)
    val rows = hourly.filter { day != null && it.time.startsWith(day) }
    var metric by remember { mutableStateOf("temperature") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Hourly History", "${day ?: "Selected day"} · nearest available historical grid or station-equivalent source.")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("temperature", "precipitation", "humidity", "windSpeed", "pressure")) { item ->
                TextButton(onClick = { metric = item }) { Text(item.metricLabel(), color = if (metric == item) Palette.History else Palette.Muted) }
            }
        }
        SoftCard {
            LabeledLineChart(
                values = rows.mapNotNull { it.metric(metric) },
                labels = rows.chartLabels { it.time.historyTimeLabel() },
                color = Palette.History
            )
        }
        rows.forEachIndexed { index, item ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.time.takeLast(5), fontWeight = FontWeight.Bold)
                Text("${item.temperature?.round() ?: "--"}°")
                Text("${item.precipitation ?: "--"} in · ${item.windSpeed?.round() ?: "--"} mph", color = Palette.Muted)
            }
            if ((index + 1) % 6 == 0 && index != rows.lastIndex) {
                NativeAdSlot(AdPlacements.hourlyHistory(index + 1))
            }
        }
    }
}

@Composable
private fun ForecastScreen(
    periods: List<ForecastPeriod>,
    hourly: List<HourlyForecast>,
    open: (Screen) -> Unit,
    openHourlyFishing: (String?) -> Unit,
    openHourlyForecast: (String?) -> Unit
) {
    val dailyStatsByDate = hourly.dailyForecastStatsByDate()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Next 7 Days", "National Weather Service forecast periods where available.")
        SoftCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hourly Forecast", fontWeight = FontWeight.Black)
                    Text("${hourly.size.coerceAtMost(168)} forecast hours available", color = Palette.Muted)
                }
                Button(onClick = { openHourlyForecast(null) }, enabled = hourly.isNotEmpty()) { Text("Open") }
            }
        }
        SoftCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Outdoor Activities", fontWeight = FontWeight.Black)
                    Text("Fishing, hunting, hiking, camping, boating, events, running/walking, biking, surfing, beach, and games", color = Palette.Muted)
                }
                Button(onClick = { open(Screen.OutdoorActivities) }, enabled = hourly.isNotEmpty()) { Text("Open") }
            }
        }
        periods.forEachIndexed { index, period ->
            val date = period.startTime?.take(10)
            ForecastDetailCard(period, dailyStatsByDate[date], onClick = { openHourlyForecast(date) })
            if ((index + 1) % 4 == 0 && index != periods.lastIndex) {
                NativeAdSlot(AdPlacements.forecastDates(index + 1))
            }
        }
    }
}

@Composable
private fun FishingForecastScreen(bundle: WeatherBundle, openHourlyFishing: (String?) -> Unit) {
    val dailyScores = WeatherCalculations.dailyFishingScores(bundle.hourlyForecast, bundle.alerts)
    val hourlyScores = WeatherCalculations.hourlyFishingScores(bundle.hourlyForecast, bundle.alerts)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Fishing Forecast", "Favorable fishing days and hourly windows based on weather conditions.")
        if (dailyScores.isEmpty()) {
            SoftCard { Text("Fishing forecast needs hourly forecast data for this location.") }
            return
        }
        PageTitle("Daily outlook", "Tap a day to see its hourly fishing forecast.")
        dailyScores.take(7).forEachIndexed { index, score ->
            FishingScoreCard(score, onClick = { openHourlyFishing(score.timeKey) })
            if ((index + 1) % 3 == 0 && index != dailyScores.take(7).lastIndex) {
                NativeAdSlot(AdPlacements.fishingDaily(index + 1))
            }
        }
        SoftCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("Best upcoming window")
                    val best = hourlyScores.maxByOrNull { it.score }
                    Text(best?.let { "${it.label} · ${it.rating}" } ?: "Unavailable", fontSize = 22.sp, fontWeight = FontWeight.Black, color = best?.scoreColor() ?: Palette.Ink)
                    Text(best?.reasons?.joinToString(" · ") ?: "No hourly score available", color = Palette.Muted)
                }
                Button(onClick = { openHourlyFishing(null) }, enabled = hourlyScores.isNotEmpty()) { Text("Hourly") }
            }
        }
        SoftCard {
            Text("Fishing favorability is a weather-based estimate, not a safety guarantee. Always check local regulations, water conditions, lightning risk, and marine or river advisories before going out.", color = Palette.Muted, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun OutdoorActivitiesScreen(bundle: WeatherBundle, openActivity: (String) -> Unit) {
    val activities = bundle.outdoorActivities()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Outdoor Activities", "Activity forecasts are separate from farm planning.")
        SoftCard {
            Text("Outdoor activity forecasts are informational estimates based on available weather data. Conditions can change quickly. Always use personal judgment and follow local safety guidance.", color = Palette.Muted, lineHeight = 20.sp)
        }
        if (bundle.hourlyForecast.isEmpty()) {
            Notice("Outdoor activity scores need hourly forecast data. Try refreshing this location.", isError = true)
        }
        activities.forEach { activity ->
            OutdoorActivityCard(activity, onClick = { openActivity(activity.id) })
        }
    }
}

@Composable
private fun OutdoorActivityDetailScreen(
    bundle: WeatherBundle,
    activityId: String?,
    open: (Screen) -> Unit,
    openHourlyFishing: (String?) -> Unit
) {
    val activity = bundle.outdoorActivities().firstOrNull { it.id == activityId } ?: bundle.outdoorActivities().firstOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (activity == null) {
            Notice("Outdoor activity forecast is not available.", isError = true)
            return
        }
        PageTitle(activity.name, activity.shortSummary)
        OutdoorActivityCard(activity)
        OutdoorActivitySevenDayOutlook(bundle, activity.id)
        SoftCard(borderColor = activity.scoreColor()) {
            Label("Weather factors")
            activity.weatherFactors.forEach { Text(it, color = Palette.Muted, lineHeight = 19.sp) }
        }
        SoftCard {
            Label("Forecast details")
            activity.detailItems.forEach { item ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(item.label, color = Palette.Muted, modifier = Modifier.weight(1f))
                    Text(item.value, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
            }
        }
        if (activity.id == "fishing") {
            Button(onClick = { open(Screen.Fishing) }, modifier = Modifier.fillMaxWidth()) { Text("Open daily fishing forecast") }
            Button(onClick = { openHourlyFishing(null) }, modifier = Modifier.fillMaxWidth()) { Text("Open hourly fishing forecast") }
        }
        if (activity.disclaimerRequired || activity.disclaimer.isNotBlank()) {
            SoftCard(borderColor = Palette.Forecast) {
                Text(activity.disclaimer.ifBlank { "Outdoor activity forecasts are informational estimates based on available weather data. Conditions can change quickly. Always use personal judgment and follow local safety guidance." }, color = Palette.Muted, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun OutdoorActivitySevenDayOutlook(bundle: WeatherBundle, activityId: String) {
    val outlooks = bundle.dailyOutlooksForActivity(activityId)
    SoftCard(borderColor = Palette.History) {
        Label("7-day activity outlook")
        if (outlooks.isEmpty()) {
            Text("Not available", color = Palette.Muted)
        } else {
            outlooks.forEach { outlook ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(outlook.date.forecastDateLabel(), fontWeight = FontWeight.Black)
                        Text(outlook.summary, color = Palette.Muted, lineHeight = 18.sp)
                        Text(outlook.factors.joinToString("  |  "), color = Palette.Muted, fontSize = 12.sp)
                    }
                    Text(outlook.scoreLabel, color = outlook.score.activityScoreColor(), fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun OutdoorActivityCard(activity: OutdoorActivity, onClick: (() -> Unit)? = null) = SoftCard(
    modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
    borderColor = activity.scoreColor()
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(activity.name, fontWeight = FontWeight.Black, fontSize = 18.sp)
            Text(activity.shortSummary, color = Palette.Muted, lineHeight = 19.sp)
            Text(activity.weatherFactors.take(3).joinToString("  |  "), color = Palette.Muted, fontSize = 12.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(activity.scoreLabel, color = activity.scoreColor(), fontWeight = FontWeight.Black)
            Text("${activity.score}", color = activity.scoreColor(), fontSize = 24.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun OutdoorActivitiesPreview(bundle: WeatherBundle, onClick: () -> Unit) {
    val best = bundle.outdoorActivities().maxByOrNull { it.score }
    SoftCard(Modifier.clickable(onClick = onClick), borderColor = Palette.History) {
        Label("Best outdoor option")
        Text(best?.let { "${it.name}: ${it.scoreLabel}" } ?: "Not available", fontSize = 20.sp, fontWeight = FontWeight.Black, color = best?.scoreColor() ?: Palette.Ink)
        Text(best?.shortSummary ?: "Hourly forecast data is needed for activity scoring.", color = Palette.Muted)
    }
}

@Composable
private fun HourlyFishingForecastScreen(bundle: WeatherBundle, selectedDay: String?) {
    val allHourlyScores = WeatherCalculations.hourlyFishingScores(bundle.hourlyForecast, bundle.alerts)
    val hourlyScores = selectedDay?.let { day -> allHourlyScores.filter { it.timeKey.take(10) == day } } ?: allHourlyScores.take(24)
    val title = selectedDay?.let { "Hourly Fishing - ${WeatherCalculations.formatDay(it)}" } ?: "Hourly Fishing Forecast"
    val subtitle = selectedDay?.let { "Hourly fishing windows for the selected daily outlook." } ?: "Next 24 forecast hours ranked for fishing conditions."
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle(title, subtitle)
        if (hourlyScores.isEmpty()) {
            SoftCard { Text("Hourly fishing forecast needs hourly forecast data for this location.") }
            return
        }
        hourlyScores.forEachIndexed { index, score ->
            FishingScoreCard(score, compact = true)
            if ((index + 1) % 6 == 0 && index != hourlyScores.lastIndex) {
                NativeAdSlot(AdPlacements.fishingHourly(index + 1))
            }
        }
        SoftCard {
            Text("Use this as a weather-based planning aid. Check local water, lightning, and safety conditions before going out.", color = Palette.Muted, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun HourlyForecastScreen(hours: List<HourlyForecast>, selectedDay: String?) {
    var metric by remember { mutableStateOf("temperature") }
    val displayHours = selectedDay?.let { day -> hours.filter { it.startTime.take(10) == day } } ?: hours.take(72)
    val title = selectedDay?.let { "Hourly Forecast - ${WeatherCalculations.formatDay(it)}" } ?: "Hourly Forecast"
    val subtitle = selectedDay?.let { "Hour-by-hour forecast detail for the selected day." } ?: "Hour-by-hour NWS forecast detail for upcoming conditions."
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle(title, subtitle)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("temperature", "precipitation", "humidity", "uv", "aqi")) { item ->
                TextButton(onClick = { metric = item }) { Text(item.forecastMetricLabel(), color = if (metric == item) Palette.Forecast else Palette.Muted) }
            }
        }
        val chartHours = displayHours.take(48)
        SoftCard {
            LabeledLineChart(
                values = chartHours.mapNotNull { it.metric(metric) },
                labels = chartHours.chartLabels { it.startTime.forecastTimeLabel() },
                color = Palette.Forecast
            )
        }
        if (displayHours.isEmpty()) {
            SoftCard { Text("Hourly NWS forecast is unavailable for this point.") }
        }
        val listedHours = displayHours
        listedHours.forEachIndexed { index, hour ->
            SoftCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(hour.startTime.forecastTimeLabel(), fontWeight = FontWeight.Black)
                        Text(hour.shortForecast, color = Palette.Muted)
                        Text("${hour.windSpeed ?: "--"} ${hour.windDirection ?: ""}", color = Palette.Muted, fontSize = 12.sp)
                        val extras = listOf(
                            hour.uvIndex?.uvLabel() ?: "UV --",
                            hour.airQualityIndex?.aqiLabel() ?: "AQI --",
                            hour.isDaylight?.let { if (it) "Daylight" else "Night" } ?: "Day/night --"
                        ).joinToString("  |  ")
                        Text(extras, color = Palette.Muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${hour.temperature ?: "--"}°${hour.unit}", color = Palette.Forecast, fontSize = 24.sp, fontWeight = FontWeight.Black)
                        Text("${hour.probabilityOfPrecipitation ?: 0}% rain", color = Palette.Muted, fontSize = 12.sp)
                        Text("${hour.relativeHumidity ?: "--"}% humidity", color = Palette.Muted, fontSize = 12.sp)
                    }
                }
            }
            if ((index + 1) % 6 == 0 && index != listedHours.lastIndex) {
                NativeAdSlot(AdPlacements.hourlyForecast(index + 1))
            }
        }
    }
}

@Composable
private fun AlertsScreen(bundle: WeatherBundle) {
    val alerts = bundle.alerts
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Alerts & Severe Outlook", "Local NWS alerts first, then national SPC severe-storm guidance.")
        Label("NWS active alerts")
        if (alerts.isEmpty()) SoftCard { Text("No active NWS alerts, watches, or warnings for this point.", color = Palette.Muted) }
        alerts.forEachIndexed { index, alert ->
            SoftCard(borderColor = alert.type.color()) {
                Text(alert.type.name, color = alert.type.color(), fontWeight = FontWeight.Black)
                Text(alert.event, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text("Severity ${alert.severity} · Urgency ${alert.urgency} · Certainty ${alert.certainty}", color = Palette.Muted)
                Text(alert.area)
                Text(alert.instruction, color = Palette.Muted, lineHeight = 20.sp)
            }
            if ((index + 1) % 3 == 0 && index != alerts.lastIndex) {
                NativeAdSlot(AdPlacements.alerts(index + 1))
            }
        }
        Label("SPC severe outlook")
        SpcAlertOutlookSection(bundle.spcOutlooks)
    }
}

@Composable
private fun SpcAlertOutlookSection(outlooks: List<SpcOutlook>) {
    val uriHandler = LocalUriHandler.current
    if (outlooks.isEmpty()) {
        SoftCard {
            Text("SPC outlook data is unavailable right now.", color = Palette.Muted)
            TextButton(onClick = { uriHandler.openUri("https://www.spc.noaa.gov/products/outlook/") }) {
                Text("Open SPC outlooks")
            }
        }
        return
    }
    outlooks.take(3).forEach { outlook ->
        SoftCard(borderColor = outlook.riskColor()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("${outlook.day}: ${outlook.riskCategory.titleCaseRisk()}", color = outlook.riskColor(), fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Text(outlook.summary, color = Palette.Muted, lineHeight = 20.sp)
                    outlook.validPeriod?.let { Text(it, color = Palette.Muted, fontSize = 12.sp) }
                    outlook.issued?.let { Text(it, color = Palette.Muted, fontSize = 12.sp) }
                }
                TextButton(onClick = { uriHandler.openUri(outlook.url) }) { Text("Open") }
            }
        }
    }
    SoftCard {
        Text("SPC outlooks describe broad severe-thunderstorm potential. They are not local warnings; use NWS watches, warnings, and emergency messages for immediate action.", color = Palette.Muted, lineHeight = 20.sp)
    }
}

@Composable
private fun SettingsScreen(
    open: (Screen) -> Unit,
    dailyReminderEnabled: Boolean,
    dailyReminderHour: Int,
    isPremiumAdFree: Boolean,
    cropProfile: String,
    onDailyReminderChange: (Boolean) -> Unit,
    onDailyReminderHourChange: (Int) -> Unit,
    onCropProfile: (String) -> Unit,
    onBuyPremium: (Activity) -> Unit,
    onRestorePremium: () -> Unit,
    onMessage: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            onDailyReminderChange(true)
        } else {
            onMessage("Notification permission was not granted. Daily reminder is still off.", true)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Settings", "Local preferences stay on this device.")
        SoftCard(borderColor = if (isPremiumAdFree) Palette.History else Palette.Forecast) {
            Text("Premium ad-free", fontWeight = FontWeight.Black)
            Text(
                if (isPremiumAdFree) "Active. App Open ads and native ads are disabled."
                else "Remove App Open ads and native ads with a Play subscription.",
                color = Palette.Muted,
                lineHeight = 20.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val activity = context.findActivity()
                        if (activity == null) onMessage("Purchase is not available right now.", true)
                        else onBuyPremium(activity)
                    },
                    enabled = !isPremiumAdFree,
                    modifier = Modifier.weight(1f)
                ) { Text(if (isPremiumAdFree) "Subscribed" else "Subscribe") }
                TextButton(onClick = onRestorePremium, modifier = Modifier.weight(1f)) {
                    Text("Restore")
                }
            }
        }
        SoftCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Daily weather reminder", fontWeight = FontWeight.Bold)
                    Text("A local ${dailyReminderHour.reminderTimeLabel()} reminder to check FarmerCast.", color = Palette.Muted)
                }
                Switch(
                    checked = dailyReminderEnabled,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            onDailyReminderChange(false)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onDailyReminderChange(true)
                        }
                    }
                )
            }
            Label("Alert time")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(5, 6, 7, 8, 9, 12, 17, 18)) { hour ->
                    TextButton(onClick = { onDailyReminderHourChange(hour) }) {
                        Text(
                            hour.reminderTimeLabel(),
                            color = if (hour == dailyReminderHour) Palette.History else Palette.Muted,
                            fontWeight = if (hour == dailyReminderHour) FontWeight.Black else FontWeight.Bold
                        )
                    }
                }
            }
        }
        SoftCard(Modifier.clickable { open(Screen.Farm) }) {
            Text("Farm Risk Dashboard", fontWeight = FontWeight.Bold)
            Text("Frost, rain, spray, irrigation, heat, severe weather, notes, and harvest guidance.", color = Palette.Muted)
        }
        CropProfileCard(cropProfile, onCropProfile)
        SoftCard { Text("Offline cache enabled", fontWeight = FontWeight.Bold) }
        SoftCard { Text("Temperature: °F\nWind speed: mph\nPrecipitation: inches\nPressure: hPa") }
        Button(onClick = { open(Screen.Sources) }, modifier = Modifier.fillMaxWidth()) { Text("Data Sources / Disclaimer") }
    }
}

@Composable
private fun SourcesScreen() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTitle("Data Sources", "Official data, independent app.")
        SourceLink("National Weather Service", "Forecast periods, active alerts, watches, warnings, advisories.", "https://www.weather.gov/")
        SourceLink("NOAA Storm Prediction Center", "Day 1-3 national convective outlook summaries and official product links for severe thunderstorm risk.", "https://www.spc.noaa.gov/products/outlook/")
        SourceLink("Open-Meteo Weather APIs", "Past 7 days hourly history, forecast fallback, UV index, sunrise, sunset, and daylight details.", "https://open-meteo.com/")
        SourceRow("Moon Status", "Daily moon status is an approximate in-app calculation from the forecast date.")
        SourceLink("Open-Meteo Air Quality API", "Hourly and daily U.S. AQI estimates where available.", "https://open-meteo.com/en/docs/air-quality-api")
        SourceLink("U.S. Census Geocoder + ZIP lookup", "Manual U.S. location search by address, city, or ZIP code.", "https://geocoding.geo.census.gov/geocoder/")
        SourceRow("Farm Risk Dashboard", "MVP farm guidance is estimated from loaded forecast, alerts, humidity, wind, temperature, and rainfall. Add soil sensors/API, OpenET, U.S. Drought Monitor, AQI/smoke, and NASA POWER solar data for production-grade agriculture metrics.")
        SoftCard {
            Text("Disclaimer", fontWeight = FontWeight.Black)
            Text("FarmerCast is an independent app and is not affiliated with, endorsed by, sponsored by, or operated by NOAA, the National Weather Service, the U.S. Census Bureau, Open-Meteo, or any government agency. Weather and farm-risk information is provided for general planning only and may be delayed, incomplete, estimated, unavailable, or different from actual conditions at your farm location. Always follow official alerts, local authorities, agricultural extension guidance, product labels, and professional advice for important farm, safety, crop, livestock, irrigation, spraying, insurance, legal, or financial decisions.", color = Palette.Muted, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun BottomNav(selected: Screen, open: (Screen) -> Unit) {
    NavigationBar(containerColor = Palette.Surface) {
        listOf(
            Screen.Dashboard to (Icons.Outlined.Home to "Home"),
            Screen.Farm to (Icons.Outlined.Info to "Farm"),
            Screen.Past to (Icons.Outlined.History to "Past"),
            Screen.Forecast to (Icons.Outlined.Cloud to "Forecast"),
            Screen.OutdoorActivities to (Icons.Outlined.GridView to "Outdoor"),
            Screen.Alerts to (Icons.Outlined.ErrorOutline to "Severe"),
            Screen.Locations to (Icons.Outlined.Place to "Locations")
        ).forEach { (screen, pair) ->
            NavigationBarItem(
                selected = selected == screen,
                onClick = { open(screen) },
                icon = { Icon(pair.first, contentDescription = null) },
                label = { Text(pair.second) }
            )
        }
    }
}

@Composable private fun SoftCard(modifier: Modifier = Modifier, borderColor: Color = Palette.Line, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = Palette.Surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable private fun Label(text: String) = Text(text, color = Palette.Muted, fontSize = 14.sp)
@Composable private fun PageTitle(title: String, subtitle: String) { Column { Text(title, fontSize = 22.sp, fontWeight = FontWeight.Black); Text(subtitle, color = Palette.Muted) } }
@Composable private fun Notice(text: String, isError: Boolean = false) = SoftCard(borderColor = if (isError) Palette.Warning else Palette.Forecast) { Text(text) }
@Composable private fun IconTile(icon: ImageVector, onClick: () -> Unit) = Box(Modifier.size(46.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null) }

@Composable
private fun ResultRow(location: WeatherLocation, onClick: () -> Unit, onRemove: (() -> Unit)? = null) = SoftCard(
    if (onRemove == null) Modifier.clickable(onClick = onClick) else Modifier
) {
    val locationContentModifier = if (onRemove == null) Modifier.weight(1f) else Modifier.weight(1f).clickable(onClick = onClick)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(
            modifier = locationContentModifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Place, contentDescription = null, tint = Palette.History)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(location.name, fontWeight = FontWeight.Bold)
                Text("${location.latitude}, ${location.longitude}", color = Palette.Muted, fontSize = 12.sp)
            }
        }
        if (onRemove != null) {
            TextButton(onClick = onRemove) {
                Icon(Icons.Outlined.Delete, contentDescription = null, tint = Palette.Warning, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Remove", color = Palette.Warning)
            }
        }
    }
}

@Composable
private fun AlertStrip(alert: WeatherAlert?, onClick: () -> Unit) {
    val color = alert?.type?.color() ?: Palette.HistorySoft
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = color)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(alert?.type?.name ?: "Clear", fontWeight = FontWeight.Black, color = if (alert == null) Palette.Ink else Color.White)
            Spacer(Modifier.width(10.dp))
            Text(alert?.event ?: "No active NWS alerts for this point.", color = if (alert == null) Palette.Ink else Color.White)
        }
    }
}

@Composable private fun Stat(label: String, value: String, color: Color, modifier: Modifier) = Card(modifier, shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = color)) {
    val labelColor = if (color.luminance() > 0.6f) Palette.Muted else Color.White
    Column(Modifier.padding(10.dp)) {
        Text(label, color = labelColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(value, fontWeight = FontWeight.Black, fontSize = 17.sp)
    }
}
@Composable private fun SectionHeader(title: String, action: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text(title, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f)); Button(onClick = onClick) { Text(action) } }
@Composable private fun ForecastStrip(periods: List<ForecastPeriod>) = LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(periods) { ForecastDetailMini(it) } }

@Composable
private fun ForecastDetailMini(period: ForecastPeriod) = Card(
    Modifier.width(132.dp),
    shape = RoundedCornerShape(8.dp),
    colors = CardDefaults.cardColors(containerColor = Palette.ForecastSoft)
) {
    Column(Modifier.padding(12.dp)) {
        Text(period.name, maxLines = 1)
        Text("${period.temperature ?: "--"}\u00B0", fontWeight = FontWeight.Black, fontSize = 24.sp)
        Text(period.shortForecast, color = Palette.Muted, fontSize = 12.sp, maxLines = 2)
        period.uvIndex?.let { Text(it.uvLabel(), color = Palette.Forecast, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun ForecastDetailCard(period: ForecastPeriod, dailyStats: DailyForecastStats? = null, onClick: (() -> Unit)? = null) = SoftCard(
    modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
    borderColor = Palette.Forecast
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(period.name, fontWeight = FontWeight.Black)
            Text(period.shortForecast)
            Text("${period.windSpeed ?: ""} ${period.windDirection ?: ""}", color = Palette.Muted)
        }
        Text("${period.temperature ?: "--"}\u00B0${period.unit}", color = Palette.Forecast, fontSize = 30.sp, fontWeight = FontWeight.Black)
    }
    val date = dailyStats?.date ?: period.startTime?.take(10)
    val dailyDetails = listOf(
        date?.forecastDateLabel() ?: "Date --",
        "Low ${dailyStats?.low?.let { "$it\u00B0F" } ?: "--"}",
        "High ${dailyStats?.high?.let { "$it\u00B0F" } ?: "--"}",
        "Rain ${dailyStats?.rainChance?.let { "$it%" } ?: "--"}"
    ).joinToString("  |  ")
    Text(dailyDetails, color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    val hourlyDetails = listOf(
        "Humidity ${dailyStats?.avgHumidity?.let { "$it%" } ?: "--"}",
        "Peak wind ${dailyStats?.peakWind?.round()?.let { "$it mph" } ?: "--"}"
    ).joinToString("  |  ")
    Text(hourlyDetails, color = Palette.Muted, fontSize = 12.sp)
    val sunDetails = listOf(
        "Sunrise ${period.sunrise?.timeOnlyLabel() ?: "--"}",
        "Sunset ${period.sunset?.timeOnlyLabel() ?: "--"}"
    ).joinToString("  |  ")
    Text(sunDetails, color = Palette.Muted, fontSize = 12.sp)
    val moonPhase = period.moonPhase ?: period.startTime?.take(10)?.moonPhaseValue()
    val environmentDetails = listOf(
        period.uvIndex?.uvLabel() ?: "UV --",
        period.airQualityIndex?.aqiLabel() ?: "AQI --",
        moonPhase?.moonPhaseLabel() ?: "Moon --"
    ).joinToString("  |  ")
    Text(environmentDetails, color = Palette.Muted, fontSize = 12.sp)
}

@Composable
private fun EnhancedForecastMini(period: ForecastPeriod) = Card(
    Modifier.width(132.dp),
    shape = RoundedCornerShape(8.dp),
    colors = CardDefaults.cardColors(containerColor = Palette.ForecastSoft)
) {
    Column(Modifier.padding(12.dp)) {
        Text(period.name, maxLines = 1)
        Text("${period.temperature ?: "--"}Â°", fontWeight = FontWeight.Black, fontSize = 24.sp)
        Text(period.shortForecast, color = Palette.Muted, fontSize = 12.sp, maxLines = 2)
        period.uvIndex?.let { Text(it.uvLabel(), color = Palette.Forecast, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun EnhancedForecastCard(period: ForecastPeriod, onClick: (() -> Unit)? = null) = SoftCard(
    modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
    borderColor = Palette.Forecast
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(period.name, fontWeight = FontWeight.Black)
            Text(period.shortForecast)
            Text("${period.windSpeed ?: ""} ${period.windDirection ?: ""}", color = Palette.Muted)
        }
        Text("${period.temperature ?: "--"}Â°${period.unit}", color = Palette.Forecast, fontSize = 30.sp, fontWeight = FontWeight.Black)
    }
    val sunDetails = listOfNotNull(
        period.sunrise?.timeOnlyLabel()?.let { "Sunrise $it" },
        period.sunset?.timeOnlyLabel()?.let { "Sunset $it" }
    ).joinToString("  |  ")
    if (sunDetails.isNotBlank()) {
        Text(sunDetails, color = Palette.Muted, fontSize = 12.sp)
    }
    val environmentDetails = listOfNotNull(
        period.uvIndex?.uvLabel(),
        period.airQualityIndex?.aqiLabel(),
        period.moonPhase?.moonPhaseLabel()
    ).joinToString("  |  ")
    if (environmentDetails.isNotBlank()) {
        Text(environmentDetails, color = Palette.Muted, fontSize = 12.sp)
    }
}
@Composable private fun ForecastMini(period: ForecastPeriod) = Card(Modifier.width(116.dp), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = Palette.ForecastSoft)) { Column(Modifier.padding(12.dp)) { Text(period.name); Text("${period.temperature ?: "--"}°", fontWeight = FontWeight.Black, fontSize = 24.sp); Text(period.shortForecast, color = Palette.Muted, fontSize = 12.sp, maxLines = 2) } }
@Composable private fun ForecastCard(period: ForecastPeriod, onClick: (() -> Unit)? = null) = SoftCard(modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)) { Text(period.name, fontWeight = FontWeight.Black); Text("${period.temperature ?: "--"}°${period.unit}", color = Palette.Forecast, fontSize = 32.sp, fontWeight = FontWeight.Black); Text(period.shortForecast); Text("${period.windSpeed ?: ""} ${period.windDirection ?: ""}", color = Palette.Muted) }
@Composable private fun SourceRow(title: String, body: String) = SoftCard { Text(title, fontWeight = FontWeight.Black); Text(body, color = Palette.Muted, lineHeight = 20.sp) }
@Composable private fun SourceLink(title: String, body: String, url: String) {
    val uriHandler = LocalUriHandler.current
    SoftCard(Modifier.clickable { uriHandler.openUri(url) }) {
        Text(title, fontWeight = FontWeight.Black)
        Text(body, color = Palette.Muted, lineHeight = 20.sp)
        Text(url, color = Palette.History, lineHeight = 20.sp)
    }
}

@Composable
private fun WeatherEventsCard(events: List<String>) = SoftCard(borderColor = Palette.History) {
    val rows = events.ifEmpty { listOf("Last 7 days: no major weather changes") }
    rows.take(5).forEachIndexed { index, event ->
        val parts = event.split(":", limit = 2)
        val day = parts.firstOrNull()?.trim().orEmpty()
        val detail = parts.getOrNull(1)?.trim()?.replaceFirstChar { it.titlecase(Locale.US) } ?: event
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(
                        color = event.eventAccentColor(),
                        shape = RoundedCornerShape(8.dp)
                    )
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(day, fontWeight = FontWeight.Black)
                Text(detail, color = Palette.Muted, lineHeight = 18.sp)
            }
        }
        if (index != rows.take(5).lastIndex) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Palette.Line)
            )
        }
    }
}

@Composable
private fun FishingPreview(bundle: WeatherBundle, open: (Screen) -> Unit, openHourlyFishing: (String?) -> Unit) {
    val bestDay = WeatherCalculations.dailyFishingScores(bundle.hourlyForecast, bundle.alerts).maxByOrNull { it.score }
    SoftCard {
        if (bestDay == null) {
            Text("Fishing outlook unavailable until hourly forecast loads.", color = Palette.Muted)
        } else {
            Label("Best upcoming day")
            Text("${bestDay.label} · ${bestDay.rating}", fontSize = 20.sp, fontWeight = FontWeight.Black, color = bestDay.scoreColor())
            Text(bestDay.reasons.joinToString(" · "), color = Palette.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                Button(onClick = { open(Screen.Fishing) }) { Text("Daily") }
                Button(onClick = { openHourlyFishing(null) }) { Text("Hourly") }
            }
        }
    }
}

@Composable
private fun FishingScoreCard(score: FishingScore, compact: Boolean = false, onClick: (() -> Unit)? = null) = SoftCard(
    modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
    borderColor = score.scoreColor()
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(score.label, fontWeight = FontWeight.Black)
            if (!compact) Text(score.reasons.joinToString(" · "), color = Palette.Muted, lineHeight = 19.sp)
            else Text(score.reasons.firstOrNull() ?: "weather-based score", color = Palette.Muted, fontSize = 12.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${score.score}", color = score.scoreColor(), fontSize = 26.sp, fontWeight = FontWeight.Black)
            Text(score.rating, color = Palette.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun NativeAdSlot(placement: String) {
    if (LocalAdFree.current) return
    val context = LocalContext.current
    val adUnitId = context.stringResourceByName("applovin_native_ad_unit_id")
    var sdkReady by remember { mutableStateOf(AppLovinMax.isReady) }
    var adContainer by remember { mutableStateOf<FrameLayout?>(null) }

    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { viewContext ->
            FrameLayout(viewContext).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                visibility = View.GONE
                adContainer = this
            }
        }
    )

    DisposableEffect(Unit) {
        AppLovinMax.initialize(context)
        val removeListener = AppLovinMax.onReady { sdkReady = true }
        onDispose { removeListener() }
    }

    DisposableEffect(adContainer, adUnitId, placement, sdkReady) {
        val container = adContainer
        val activity = context.findActivity()
        if (container == null || activity == null || adUnitId.isBlank() || adUnitId.startsWith("YOUR_")) {
            container?.collapseNativeAd()
            onDispose { }
        } else if (!sdkReady) {
            container.collapseNativeAd()
            onDispose { }
        } else {
            var loadedAd: MaxAd? = null
            val nativeAdLoader = MaxNativeAdLoader(adUnitId, activity).apply {
                setPlacement(placement)
                setNativeAdListener(object : MaxNativeAdListener() {
                    override fun onNativeAdLoaded(nativeAdView: MaxNativeAdView?, ad: MaxAd) {
                        loadedAd?.let { this@apply.destroy(it) }
                        loadedAd = ad
                        container.removeAllViews()
                        if (nativeAdView == null) {
                            container.collapseNativeAd()
                        } else {
                            container.addView(
                                nativeAdView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                )
                            )
                            container.visibility = View.VISIBLE
                        }
                    }

                    override fun onNativeAdLoadFailed(adUnitId: String, error: MaxError) {
                        container.collapseNativeAd()
                    }
                })
            }
            runCatching { nativeAdLoader.loadAd(createFarmerCastNativeAdView(activity)) }
                .onFailure { container.collapseNativeAd() }
            onDispose {
                loadedAd?.let { nativeAdLoader.destroy(it) }
                nativeAdLoader.destroy()
            }
        }
    }
}

private fun createFarmerCastNativeAdView(context: Context): MaxNativeAdView {
    val binder = MaxNativeAdViewBinder.Builder(R.layout.farmercast_native_ad)
        .setTitleTextViewId(R.id.title_text_view)
        .setBodyTextViewId(R.id.body_text_view)
        .setIconImageViewId(R.id.icon_image_view)
        .setOptionsContentViewGroupId(R.id.ad_options_view)
        .setCallToActionButtonId(R.id.cta_button)
        .build()
    return MaxNativeAdView(binder, context)
}

private fun FrameLayout.collapseNativeAd() {
    removeAllViews()
    visibility = View.GONE
}

private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private object AppLovinMax {
    @Volatile
    var isReady: Boolean = false
        private set

    @Volatile
    private var didStartInitialization: Boolean = false

    @Volatile
    private var isShowingAppOpenAd: Boolean = false

    @Volatile
    private var pendingAppOpenShow: Boolean = false

    @Volatile
    private var lastBackgroundAtMillis: Long? = null

    private var appOpenAd: MaxAppOpenAd? = null
    private val readyListeners = CopyOnWriteArrayList<() -> Unit>()
    private const val APP_OPEN_RETURN_COOLDOWN_MILLIS = 5 * 60 * 1000L

    fun initialize(context: Context) {
        if (isReady) return
        val appContext = context.applicationContext
        val sdk = AppLovinSdk.getInstance(appContext)
        if (sdk.isInitialized) {
            markReady()
            return
        }
        if (didStartInitialization) return

        val sdkKey = appContext.stringResourceByName("applovin_sdk_key")
        if (sdkKey.isBlank() || sdkKey.startsWith("YOUR_")) return

        didStartInitialization = true
        val configuration = AppLovinSdkInitializationConfiguration
            .builder(sdkKey, appContext)
            .setMediationProvider(AppLovinMediationProvider.MAX)
            .build()

        sdk.initialize(configuration) {
            prepareAppOpenAd(appContext)
            markReady()
        }
    }

    fun onAppBackgrounded() {
        lastBackgroundAtMillis = System.currentTimeMillis()
    }

    fun showAppOpenAdIfReturning(activity: Activity) {
        val backgroundedAt = lastBackgroundAtMillis
        val wasAwayLongEnough = backgroundedAt != null &&
            System.currentTimeMillis() - backgroundedAt >= APP_OPEN_RETURN_COOLDOWN_MILLIS
        if (!wasAwayLongEnough) {
            initialize(activity)
            return
        }
        lastBackgroundAtMillis = null
        showAppOpenAd(activity)
    }

    private fun showAppOpenAd(activity: Activity) {
        initialize(activity)
        val appOpenAdUnitId = activity.stringResourceByName("applovin_app_open_ad_unit_id")
        if (appOpenAdUnitId.isBlank() || appOpenAdUnitId.startsWith("YOUR_")) return
        onReady {
            val ad = appOpenAd ?: prepareAppOpenAd(activity.applicationContext) ?: return@onReady
            if (isShowingAppOpenAd) return@onReady
            if (ad.isReady) {
                isShowingAppOpenAd = true
                pendingAppOpenShow = false
                runCatching { ad.showAd() }
                    .onFailure {
                        isShowingAppOpenAd = false
                        pendingAppOpenShow = false
                    }
            } else {
                pendingAppOpenShow = true
                if (!ad.isLoading) {
                    runCatching { ad.loadAd() }
                        .onFailure { pendingAppOpenShow = false }
                }
            }
        }
    }

    fun onReady(listener: () -> Unit): () -> Unit {
        if (isReady) {
            listener()
            return {}
        }
        readyListeners.add(listener)
        return { readyListeners.remove(listener) }
    }

    private fun prepareAppOpenAd(context: Context): MaxAppOpenAd? {
        val appOpenAdUnitId = context.stringResourceByName("applovin_app_open_ad_unit_id")
        appOpenAd?.let { existing ->
            if (appOpenAdUnitId.isBlank() || appOpenAdUnitId.startsWith("YOUR_")) return existing
        }
        if (appOpenAdUnitId.isBlank() || appOpenAdUnitId.startsWith("YOUR_")) {
            return null
        }
        val ad = MaxAppOpenAd(appOpenAdUnitId, context.applicationContext).apply {
            setListener(object : MaxAdListener {
                override fun onAdLoaded(ad: MaxAd) {
                    if (pendingAppOpenShow && !isShowingAppOpenAd) {
                        pendingAppOpenShow = false
                        isShowingAppOpenAd = true
                        runCatching { this@apply.showAd() }
                            .onFailure { isShowingAppOpenAd = false }
                    }
                }
                override fun onAdDisplayed(ad: MaxAd) = Unit
                override fun onAdClicked(ad: MaxAd) = Unit
                override fun onAdLoadFailed(adUnitId: String, error: MaxError) {
                    pendingAppOpenShow = false
                }
                override fun onAdDisplayFailed(ad: MaxAd, error: MaxError) {
                    isShowingAppOpenAd = false
                    pendingAppOpenShow = false
                    runCatching { loadAd() }
                }
                override fun onAdHidden(ad: MaxAd) {
                    isShowingAppOpenAd = false
                    pendingAppOpenShow = false
                    runCatching { loadAd() }
                }
            })
        }
        appOpenAd = ad
        runCatching { ad.loadAd() }
        return ad
    }

    private fun markReady() {
        isReady = true
        readyListeners.forEach { it() }
        readyListeners.clear()
    }
}

private fun Context.stringResourceByName(name: String): String {
    val resourceId = resources.getIdentifier(name, "string", packageName)
    return if (resourceId == 0) "" else getString(resourceId)
}

private fun FrameLayout.setAdPlaceholder(message: String) {
    removeAllViews()
    addView(
        TextView(context).apply {
            text = message
            textSize = 12f
            setTextColor(android.graphics.Color.rgb(96, 105, 88))
            setPadding(24, 18, 24, 18)
        },
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    )
}

@Composable
private fun LabeledLineChart(values: List<Double>, labels: List<String>, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LineChart(values, color)
        if (labels.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEach { Text(it, color = Palette.Muted, fontSize = 11.sp) }
            }
        }
    }
}

@Composable
private fun LineChart(values: List<Double>, color: Color = Palette.History) {
    if (values.isEmpty()) {
        Text("This metric is unavailable for the selected day.")
        return
    }
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 1.0
        val span = (max - min).takeIf { it != 0.0 } ?: 1.0
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = size.width * index / (values.lastIndex.coerceAtLeast(1))
            val y = size.height - (((value - min) / span).toFloat() * size.height * 0.82f) - 12.dp.toPx()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
        values.forEachIndexed { index, value ->
            val x = size.width * index / (values.lastIndex.coerceAtLeast(1))
            val y = size.height - (((value - min) / span).toFloat() * size.height * 0.82f) - 12.dp.toPx()
            drawCircle(color, radius = 3.dp.toPx(), center = Offset(x, y))
        }
    }
}

private object Palette {
    val Background = Color(0xFFF7FBFB)
    val Surface = Color.White
    val Ink = Color(0xFF172326)
    val Muted = Color(0xFF647477)
    val Line = Color(0xFFD9E5E4)
    val History = Color(0xFF0D9BA4)
    val HistorySoft = Color(0xFFD9F4F3)
    val Forecast = Color(0xFFD99B20)
    val ForecastSoft = Color(0xFFFFF0C9)
    val Warning = Color(0xFFC9343A)
    val Watch = Color(0xFFB47700)
}

private data class FarmMetric(
    val status: String,
    val value: String,
    val detail: String,
    val color: Color,
    val risk: Int
)

private data class WorkWindow(
    val label: String,
    val score: Int,
    val rating: String,
    val reasons: List<String>
)

private data class FarmDashboard(
    val score: Int,
    val rating: String,
    val summary: String,
    val color: Color,
    val actions: List<String>,
    val frost: FarmMetric,
    val rain: FarmMetric,
    val soil: FarmMetric,
    val irrigation: FarmMetric,
    val gdd: FarmMetric,
    val spray: FarmMetric,
    val heat: FarmMetric,
    val severe: FarmMetric,
    val drought: FarmMetric,
    val fire: FarmMetric,
    val disease: FarmMetric,
    val pest: FarmMetric,
    val harvest: FarmMetric,
    val airQuality: FarmMetric,
    val solar: FarmMetric
)

private object AdPlacements {
    private const val PREFIX = "native"
    fun home(): String = "$PREFIX.home.search"
    fun homeSummary(): String = "$PREFIX.home.summary"
    fun pastDates(position: Int): String = "$PREFIX.past_dates.after_$position"
    fun forecastDates(position: Int): String = "$PREFIX.forecast_dates.after_$position"
    fun hourlyHistory(position: Int): String = "$PREFIX.hourly_history.after_$position"
    fun hourlyForecast(position: Int): String = "$PREFIX.hourly_forecast.after_$position"
    fun alerts(position: Int): String = "$PREFIX.alerts.after_$position"
    fun fishingDaily(position: Int): String = "$PREFIX.fishing_daily.after_$position"
    fun fishingHourly(position: Int): String = "$PREFIX.fishing_hourly.after_$position"
    fun farmRisk(section: String): String = "$PREFIX.farm_risk.$section"
}

private fun Double.round(): String = roundToInt().toString()
private fun Int.reminderTimeLabel(): String {
    val hour = coerceIn(0, 23)
    val displayHour = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    return "$displayHour:00 ${if (hour < 12) "AM" else "PM"}"
}
private fun String.metricLabel(): String = when (this) {
    "temperature" -> "Temp"
    "precipitation" -> "Rain"
    "humidity" -> "Humidity"
    "windSpeed" -> "Wind"
    "pressure" -> "Pressure"
    else -> this
}
private fun String.forecastMetricLabel(): String = when (this) {
    "temperature" -> "Temp"
    "precipitation" -> "Rain chance"
    "humidity" -> "Humidity"
    "uv" -> "UV"
    "aqi" -> "AQI"
    else -> this
}
private fun HourlyWeather.metric(name: String): Double? = when (name) {
    "temperature" -> temperature
    "precipitation" -> precipitation
    "humidity" -> humidity
    "windSpeed" -> windSpeed
    "pressure" -> pressure
    else -> null
}
private fun HourlyForecast.metric(name: String): Double? = when (name) {
    "temperature" -> temperature?.toDouble()
    "precipitation" -> probabilityOfPrecipitation?.toDouble()
    "humidity" -> relativeHumidity?.toDouble()
    "uv" -> uvIndex
    "aqi" -> airQualityIndex?.toDouble()
    else -> null
}
private fun Double.uvLabel(): String = "UV ${String.format(Locale.US, "%.1f", this)}"
private fun Int.aqiLabel(): String = "AQI $this"
private data class DailyForecastStats(
    val date: String,
    val low: Int?,
    val high: Int?,
    val rainChance: Int?,
    val avgHumidity: Int?,
    val peakWind: Double?
)

private fun List<HourlyForecast>.dailyForecastStatsByDate(): Map<String, DailyForecastStats> =
    groupBy { it.startTime.take(10) }
        .mapValues { (date, hours) ->
            DailyForecastStats(
                date = date,
                low = hours.mapNotNull { it.temperature }.minOrNull(),
                high = hours.mapNotNull { it.temperature }.maxOrNull(),
                rainChance = hours.mapNotNull { it.probabilityOfPrecipitation }.maxOrNull(),
                avgHumidity = hours.mapNotNull { it.relativeHumidity }.averageOrNull()?.roundToInt(),
                peakWind = hours.mapNotNull { it.windSpeed?.firstNumber() }.maxOrNull()
            )
        }

private fun String.forecastDateLabel(): String =
    runCatching {
        java.time.LocalDate.parse(this).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))
    }.getOrDefault(this)

private fun String.timeOnlyLabel(): String = runCatching {
    java.time.LocalDateTime.parse(this).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
}.getOrElse {
    runCatching { OffsetDateTime.parse(this).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US)) }
        .getOrElse { takeLast(5) }
}
private fun Double.moonPhaseLabel(): String {
    val phase = when {
        this < 0.03 || this > 0.97 -> "New moon"
        this < 0.22 -> "Waxing crescent"
        this < 0.28 -> "First quarter"
        this < 0.47 -> "Waxing gibbous"
        this < 0.53 -> "Full moon"
        this < 0.72 -> "Waning gibbous"
        this < 0.78 -> "Last quarter"
        else -> "Waning crescent"
    }
    return phase
}
private fun String.moonPhaseValue(): Double? = runCatching {
    val daysSinceKnownNewMoon = java.time.temporal.ChronoUnit.DAYS.between(
        java.time.LocalDate.of(2000, 1, 6),
        java.time.LocalDate.parse(this)
    )
    val cycle = 29.53058867
    ((daysSinceKnownNewMoon % cycle) + cycle) % cycle / cycle
}.getOrNull()
private fun String.forecastTimeLabel(): String {
    return runCatching {
        OffsetDateTime.parse(this).format(DateTimeFormatter.ofPattern("EEE h a", Locale.US))
    }.getOrElse { take(16).replace("T", " ") }
}
private fun String.historyTimeLabel(): String {
    return runCatching {
        java.time.LocalDateTime.parse(this).format(DateTimeFormatter.ofPattern("MMM d h a", Locale.US))
    }.getOrElse { take(16).replace("T", " ") }
}

private data class OutdoorActivity(
    val id: String,
    val name: String,
    val icon: String,
    val score: Int,
    val scoreLabel: String,
    val shortSummary: String,
    val weatherFactors: List<String>,
    val detailItems: List<ActivityDetailItem>,
    val disclaimerRequired: Boolean = false,
    val disclaimer: String = ""
)

private data class ActivityDetailItem(val label: String, val value: String)
private data class ActivityDailyOutlook(
    val date: String,
    val score: Int,
    val scoreLabel: String,
    val summary: String,
    val factors: List<String>
)

private fun WeatherBundle.outdoorActivities(): List<OutdoorActivity> = listOf(
    calculateFishingScore(),
    calculateHuntingScore(),
    calculateHikingScore(),
    calculateCampingScore(),
    calculateBoatingScore(),
    calculateOutdoorEventsScore(),
    calculateRunningWalkingScore(),
    calculateBikingScore(),
    calculateSurfingScore(),
    calculateBeachActivitiesScore(),
    calculateOutdoorGamesSportsScore()
)

private fun WeatherBundle.activityContext(activityHours: List<HourlyForecast> = hourlyForecast.take(24)): ActivityWeatherContext {
    val next24 = activityHours.take(24)
    val daylight = next24.filter { it.isDaylight != false }
    val overnight = next24.filter { it.isDaylight == false }.ifEmpty { next24.drop(12) }
    val forecastText = next24.joinToString(" ") { it.shortForecast }.lowercase(Locale.US)
    val date = next24.firstOrNull()?.startTime?.take(10)
    val period = forecast.firstOrNull { it.startTime?.take(10) == date } ?: forecast.firstOrNull()
    val marine = marineForecast.matchingMarineRows(next24)
    val ripCurrentRisk = alerts.any { it.event.contains("rip current", true) || it.headline.contains("rip current", true) }
    return ActivityWeatherContext(
        hours = next24,
        daylight = daylight,
        overnight = overnight,
        highTemp = next24.mapNotNull { it.temperature }.maxOrNull(),
        lowTemp = next24.mapNotNull { it.temperature }.minOrNull(),
        rainChance = next24.mapNotNull { it.probabilityOfPrecipitation }.maxOrNull(),
        avgHumidity = next24.mapNotNull { it.relativeHumidity }.averageOrNull()?.roundToInt(),
        wind = next24.mapNotNull { it.windSpeed?.firstNumber() }.maxOrNull(),
        windDirection = next24.firstOrNull { !it.windDirection.isNullOrBlank() }?.windDirection,
        pressureTrend = next24.pressureTrendLabel(),
        uv = daylight.mapNotNull { it.uvIndex }.maxOrNull(),
        aqi = next24.mapNotNull { it.airQualityIndex }.maxOrNull(),
        moonPhase = period?.moonPhase ?: date?.moonPhaseValue(),
        sunrise = period?.sunrise?.timeOnlyLabel(),
        sunset = period?.sunset?.timeOnlyLabel(),
        severeAlert = alerts.any { it.type == AlertType.Warning || it.type == AlertType.Emergency },
        alertText = alerts.joinToString(" ") { it.event },
        stormRisk = "storm" in forecastText || "thunder" in forecastText || alerts.any { it.event.contains("storm", true) || it.event.contains("lightning", true) },
        fogRisk = "fog" in forecastText,
        snowRisk = "snow" in forecastText,
        fireCaution = alerts.any { it.event.contains("Red Flag", true) || it.event.contains("Fire", true) },
        marineHours = marine,
        waveHeight = marine.mapNotNull { it.waveHeight }.maxOrNull(),
        swellHeight = marine.mapNotNull { it.swellHeight }.maxOrNull(),
        swellDirection = marine.firstOrNull { it.swellDirection != null }?.swellDirection,
        swellPeriod = marine.mapNotNull { it.swellPeriod }.maxOrNull(),
        tideStatus = marine.tideStatus(),
        waterTemperature = marine.mapNotNull { it.waterTemperature }.averageOrNull(),
        ripCurrentRisk = ripCurrentRisk
    )
}

private data class ActivityWeatherContext(
    val hours: List<HourlyForecast>,
    val daylight: List<HourlyForecast>,
    val overnight: List<HourlyForecast>,
    val highTemp: Int?,
    val lowTemp: Int?,
    val rainChance: Int?,
    val avgHumidity: Int?,
    val wind: Double?,
    val windDirection: String?,
    val pressureTrend: String,
    val uv: Double?,
    val aqi: Int?,
    val moonPhase: Double?,
    val sunrise: String?,
    val sunset: String?,
    val severeAlert: Boolean,
    val alertText: String,
    val stormRisk: Boolean,
    val fogRisk: Boolean,
    val snowRisk: Boolean,
    val fireCaution: Boolean,
    val marineHours: List<MarineForecast>,
    val waveHeight: Double?,
    val swellHeight: Double?,
    val swellDirection: Double?,
    val swellPeriod: Double?,
    val tideStatus: String,
    val waterTemperature: Double?,
    val ripCurrentRisk: Boolean
)

private fun WeatherBundle.calculateFishingScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("fishing", c)
    return activity("fishing", "Fishing", score, c, "Best time: ${bestActivityTime(c, preferLowWind = true)}", hunting = false)
}

private fun WeatherBundle.calculateHuntingScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("hunting", c)
    return activity("hunting", "Hunting", score, c, "Best time: ${bestMorningEvening(c)}", hunting = true)
}

private fun WeatherBundle.calculateHikingScore(): OutdoorActivity {
    val c = activityContext()
    val heat = heatIndex(c.highTemp?.toDouble(), c.avgHumidity)
    val score = scoreOutdoorActivity("hiking", c)
    return activity("hiking", "Hiking", score, c, "Comfort: ${if (heat >= 90) "heat caution" else "trail conditions look workable"}")
}

private fun WeatherBundle.calculateCampingScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("camping", c)
    return activity("camping", "Camping", score, c, if (c.fireCaution) "Fire/weather caution is active." else "Overnight conditions are the key factor.")
}

private fun WeatherBundle.calculateBoatingScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("boating", c)
    return activity("boating", "Boating", score, c, if (score < 50) "Safety warning: conditions may be unsafe." else "Watch wind, storms, and visibility.")
}

private fun WeatherBundle.calculateOutdoorEventsScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("events", c)
    return activity("events", "Outdoor Events", score, c, "Best part of day: ${bestActivityTime(c)}")
}

private fun WeatherBundle.calculateRunningWalkingScore(): OutdoorActivity {
    val c = activityContext()
    val heat = heatIndex(c.highTemp?.toDouble(), c.avgHumidity)
    val score = scoreOutdoorActivity("running_walking", c)
    return activity("running_walking", "Running/Walking", score, c, "Best time: ${bestActivityTime(c, preferCool = true)}")
}

private fun WeatherBundle.calculateBikingScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("biking", c)
    return activity("biking", "Biking", score, c, "Best time: ${bestActivityTime(c, preferLowWind = true)}")
}

private fun WeatherBundle.calculateSurfingScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("surfing", c)
    val summary = when {
        c.marineHours.isEmpty() -> "Marine data not available for this location."
        c.ripCurrentRisk || c.stormRisk || c.severeAlert -> "Unsafe: high rip current risk or thunderstorm/severe weather alert."
        score >= 65 -> "Best Surf Window: ${bestSurfWindow(c)}"
        else -> "Best Surf Window: ${bestSurfWindow(c)}"
    }
    return activity("surfing", "Surfing Forecast", score, c, summary, coastal = true)
}

private fun WeatherBundle.calculateBeachActivitiesScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("beach", c)
    val guidance = when {
        c.ripCurrentRisk -> "Rip current caution is active."
        c.stormRisk || c.severeAlert -> "Storm warning: avoid exposed beach areas."
        heatIndex(c.highTemp?.toDouble(), c.avgHumidity) >= 95 -> "Heat/UV caution. Best time: ${bestActivityTime(c, preferCool = true)}"
        (c.wind ?: 0.0) >= 20 -> "Windy beach warning. Best time: ${bestActivityTime(c)}"
        else -> "Best time to visit: ${bestActivityTime(c, preferCool = true)}"
    }
    return activity("beach", "Beach Activities Forecast", score, c, guidance, coastal = true)
}

private fun WeatherBundle.calculateOutdoorGamesSportsScore(): OutdoorActivity {
    val c = activityContext()
    val score = scoreOutdoorActivity("games", c)
    return activity("games", "Outdoor Games & Sports", score, c, "Best time of day to play: ${bestActivityTime(c, preferCool = true)}")
}

private fun WeatherBundle.dailyOutlooksForActivity(activityId: String): List<ActivityDailyOutlook> =
    hourlyForecast
        .groupBy { it.startTime.take(10) }
        .toSortedMap()
        .entries
        .take(7)
        .map { (date, hours) ->
            val context = activityContext(hours)
            val score = scoreOutdoorActivity(activityId, context).coerceIn(0, 100)
            ActivityDailyOutlook(
                date = date,
                score = score,
                scoreLabel = score.activityScoreLabel(),
                summary = activityReason(context),
                factors = listOf(
                    "Rain ${context.rainChance?.let { "$it%" } ?: "Not available"}",
                    "Wind ${context.wind?.round()?.let { "$it mph" } ?: "Not available"}",
                    "Temp ${context.lowTemp?.let { "$it" } ?: "--"}/${context.highTemp?.let { "$it" } ?: "--"}F",
                    if (activityId == "surfing" || activityId == "beach") {
                        context.waveHeight?.round1()?.let { "Wave $it ft" } ?: "Marine data not available"
                    } else {
                        "Humidity ${context.avgHumidity?.let { "$it%" } ?: "Not available"}"
                    }
                )
            )
        }

private fun scoreOutdoorActivity(activityId: String, c: ActivityWeatherContext): Int {
    val base = baseActivityScore(c)
    val heat = heatIndex(c.highTemp?.toDouble(), c.avgHumidity)
    return when (activityId) {
        "fishing" -> base
            .plusScore(if ((c.wind ?: 99.0) <= 10) 12 else if ((c.wind ?: 99.0) <= 18) 0 else -18)
            .plusScore(if ((c.rainChance ?: 100) <= 25) 10 else -12)
            .plusScore(if ((c.highTemp ?: 0) in 55..85) 8 else -4)
        "hunting" -> base
            .plusScore(if ((c.wind ?: 99.0) in 3.0..15.0) 10 else -8)
            .plusScore(if ((c.rainChance ?: 100) <= 35 && !c.snowRisk) 8 else -8)
            .plusScore(if ((c.lowTemp ?: 100) <= 65) 6 else 0)
        "hiking" -> base
            .plusScore(if ((c.highTemp ?: 0) in 50..82) 14 else -12)
            .plusScore(if (heat < 90) 8 else -18)
        "camping" -> base
            .plusScore(if ((c.lowTemp ?: 100) in 45..72) 12 else -12)
            .plusScore(if (!c.stormRisk && (c.wind ?: 99.0) <= 15) 12 else -18)
            .plusScore(if (!c.fireCaution) 4 else -10)
        "boating" -> base
            .plusScore(if ((c.wind ?: 99.0) <= 10) 16 else if ((c.wind ?: 99.0) <= 18) -4 else -28)
            .plusScore(if (!c.stormRisk) 10 else -30)
        "events" -> base
            .plusScore(if ((c.highTemp ?: 0) in 55..88) 10 else -8)
            .plusScore(if ((c.wind ?: 99.0) <= 18) 8 else -12)
        "running_walking" -> base
            .plusScore(if ((c.highTemp ?: 0) in 45..78) 14 else -10)
            .plusScore(if (heat < 88) 10 else -20)
            .plusScore(if ((c.aqi ?: 0) <= 100) 8 else -18)
        "biking" -> base
            .plusScore(if ((c.wind ?: 99.0) <= 12) 14 else if ((c.wind ?: 99.0) <= 20) -4 else -20)
            .plusScore(if ((c.rainChance ?: 100) <= 25) 10 else -14)
        "surfing" -> when {
            c.marineHours.isEmpty() -> 0
            c.ripCurrentRisk || c.stormRisk || c.severeAlert -> 10
            else -> base
                .plusScore(if ((c.waveHeight ?: 0.0) in 2.0..8.0) 20 else if ((c.waveHeight ?: 0.0) < 1.5) -20 else -6)
                .plusScore(if ((c.swellPeriod ?: 0.0) >= 8.0) 14 else -8)
                .plusScore(if ((c.wind ?: 99.0) <= 12) 10 else -14)
        }
        "beach" -> when {
            c.ripCurrentRisk || c.stormRisk || c.severeAlert -> 10
            else -> base
                .plusScore(if ((c.highTemp ?: 0) in 70..90) 16 else -8)
                .plusScore(if (heat < 95) 8 else -18)
                .plusScore(if ((c.uv ?: 0.0) <= 8.0) 4 else -8)
                .plusScore(if ((c.aqi ?: 0) <= 100) 4 else -12)
        }
        "games" -> when {
            c.severeAlert || c.stormRisk || heat >= 103 || (c.aqi ?: 0) >= 151 || (c.wind ?: 0.0) >= 30 -> 10
            else -> base
                .plusScore(if ((c.highTemp ?: 0) in 55..85) 14 else -10)
                .plusScore(if (heat < 92) 8 else -16)
                .plusScore(if ((c.rainChance ?: 100) <= 25) 12 else -16)
                .plusScore(if ((c.wind ?: 99.0) <= 15) 8 else -12)
                .plusScore(if ((c.avgHumidity ?: 0) <= 75) 4 else -6)
        }
        else -> base
    }
}

private fun WeatherBundle.activity(id: String, name: String, score: Int, c: ActivityWeatherContext, summaryDetail: String, hunting: Boolean = false, coastal: Boolean = false): OutdoorActivity {
    val safeScore = score.coerceIn(0, 100)
    val label = safeScore.activityScoreLabel()
    val marineUnavailable = coastal && c.marineHours.isEmpty()
    val coastalDisclaimer = "Surfing and beach activity forecasts are informational estimates based on available weather, marine, and coastal safety data. Ocean and beach conditions can change quickly. Always follow local beach flags, lifeguard instructions, posted warnings, and official safety guidance."
    val gamesDisclaimer = "Outdoor games and sports forecasts are informational estimates based on available weather data. Conditions can change quickly. Always follow local safety guidance, school or league rules, and use personal judgment before outdoor activity."
    return OutdoorActivity(
        id = id,
        name = name,
        icon = id,
        score = safeScore,
        scoreLabel = label,
        shortSummary = if (marineUnavailable) "Unavailable: Marine data not available for this location." else "$label: ${activityReason(c)} $summaryDetail",
        weatherFactors = listOf(
            "Temperature ${c.lowTemp?.let { "${it}F" } ?: "Not available"} / ${c.highTemp?.let { "${it}F" } ?: "Not available"}",
            "Rain chance ${c.rainChance?.let { "$it%" } ?: "Not available"}",
            "Wind ${c.wind?.round()?.let { "$it mph" } ?: "Not available"} ${c.windDirection ?: ""}".trim(),
            "Alerts ${if (c.severeAlert) "active severe alert" else c.alertText.ifBlank { "none active" }}",
            "Visibility ${if (c.fogRisk) "fog possible" else "Not available"}",
            "Marine ${if (c.marineHours.isEmpty()) "Marine data not available for this location" else "wave ${c.waveHeight?.round1() ?: "--"} ft, swell ${c.swellHeight?.round1() ?: "--"} ft"}"
        ) + if (id == "games") listOf("Sports: soccer, baseball/softball, basketball, tennis/pickleball, golf, cricket, volleyball, playgrounds, backyard games, and school/community games") else emptyList(),
        detailItems = listOf(
            ActivityDetailItem("Wind direction/speed", "${c.windDirection ?: "Not available"} ${c.wind?.round()?.let { "$it mph" } ?: "Not available"}"),
            ActivityDetailItem("Rain/snow chance", "${c.rainChance?.let { "$it%" } ?: "Not available"}${if (c.snowRisk) " / snow possible" else ""}"),
            ActivityDetailItem("Temperature", "${c.lowTemp?.let { "${it}F low" } ?: "Not available"} / ${c.highTemp?.let { "${it}F high" } ?: "Not available"}"),
            ActivityDetailItem("Humidity", c.avgHumidity?.let { "$it%" } ?: "Not available"),
            ActivityDetailItem("Heat index", heatIndex(c.highTemp?.toDouble(), c.avgHumidity).takeIf { it > 0.0 }?.roundToInt()?.let { "${it}F" } ?: "Not available"),
            ActivityDetailItem("Barometric pressure", c.pressureTrend),
            ActivityDetailItem("Sunrise / sunset", "${c.sunrise ?: "Not available"} / ${c.sunset ?: "Not available"}"),
            ActivityDetailItem("Moon phase", c.moonPhase?.moonPhaseLabel() ?: "Not available"),
            ActivityDetailItem("Air quality", c.aqi?.aqiLabel() ?: "Not available"),
            ActivityDetailItem("Visibility/fog", if (c.fogRisk) "Fog possible" else "Not available"),
            ActivityDetailItem("Severe weather", if (c.severeAlert || c.stormRisk) "Use caution: alert or storm signal" else "No severe signal loaded"),
            ActivityDetailItem("Wave height", c.waveHeight?.round1()?.let { "$it ft" } ?: "Marine data not available for this location"),
            ActivityDetailItem("Swell height/direction/period", if (c.swellHeight == null && c.swellDirection == null && c.swellPeriod == null) "Marine data not available for this location" else "${c.swellHeight?.round1()?.let { "$it ft" } ?: "--"} / ${c.swellDirection?.directionLabel() ?: "--"} / ${c.swellPeriod?.round1()?.let { "$it sec" } ?: "--"}"),
            ActivityDetailItem("Tide status", c.tideStatus),
            ActivityDetailItem("Water temperature", c.waterTemperature?.round()?.let { "$it F" } ?: "Marine data not available for this location"),
            ActivityDetailItem("Rip current risk", if (c.ripCurrentRisk) "Possible risk in active alerts" else "Not available")
        ) + if (id == "games") gameSportDetailItems(c) else emptyList(),
        disclaimerRequired = hunting || id == "boating" || coastal || id == "games",
        disclaimer = when {
            hunting -> "Hunting information is for planning assistance only. Always verify official hunting seasons, licenses, bag limits, legal hours, and local regulations with the appropriate state wildlife agency before hunting."
            coastal -> coastalDisclaimer
            id == "games" -> gamesDisclaimer
            else -> ""
        }
    )
}

private fun baseActivityScore(c: ActivityWeatherContext): Int = 70
    .plusScore(if ((c.rainChance ?: 100) <= 30) 8 else -14)
    .plusScore(if ((c.wind ?: 99.0) <= 15) 8 else -12)
    .plusScore(if (c.severeAlert || c.stormRisk) -30 else 6)
    .plusScore(if (c.fogRisk) -8 else 0)

private fun Int.plusScore(value: Int): Int = this + value
private fun Int.activityScoreLabel(): String = when {
    this <= 20 -> "Unsafe"
    this >= 82 -> "Excellent"
    this >= 65 -> "Good"
    this >= 45 -> "Fair"
    else -> "Poor"
}
private fun OutdoorActivity.scoreColor(): Color = when (scoreLabel) {
    "Excellent" -> Palette.History
    "Good" -> Color(0xFF5F9E3F)
    "Fair" -> Palette.Forecast
    "Unsafe" -> Color(0xFF7B1FA2)
    else -> Palette.Warning
}
private fun Int.activityScoreColor(): Color = when (activityScoreLabel()) {
    "Excellent" -> Palette.History
    "Good" -> Color(0xFF5F9E3F)
    "Fair" -> Palette.Forecast
    "Unsafe" -> Color(0xFF7B1FA2)
    else -> Palette.Warning
}
private fun activityReason(c: ActivityWeatherContext): String = when {
    c.severeAlert || c.stormRisk -> "storms or alerts may affect plans."
    (c.rainChance ?: 100) <= 25 && (c.wind ?: 99.0) <= 12 -> "low rain chance and mild wind."
    (c.rainChance ?: 100) >= 60 -> "rain chance is elevated."
    (c.wind ?: 0.0) >= 20 -> "wind may be a limiting factor."
    else -> "weather looks usable with normal caution."
}
private fun bestActivityTime(c: ActivityWeatherContext, preferCool: Boolean = false, preferLowWind: Boolean = false): String {
    val best = c.daylight.minByOrNull {
        (it.probabilityOfPrecipitation ?: 50) +
            ((it.windSpeed?.firstNumber() ?: 10.0) * if (preferLowWind) 4 else 2).roundToInt() +
            if (preferCool) ((it.temperature ?: 75) - 65).coerceAtLeast(0) else 0
    }
    return best?.startTime?.forecastTimeLabel() ?: "Not available"
}
private fun bestMorningEvening(c: ActivityWeatherContext): String {
    val morning = c.hours.firstOrNull { it.startTime.contains("T06") || it.startTime.contains("T07") || it.startTime.contains("T08") }
    val evening = c.hours.firstOrNull { it.startTime.contains("T17") || it.startTime.contains("T18") || it.startTime.contains("T19") }
    return listOfNotNull(morning?.startTime?.forecastTimeLabel(), evening?.startTime?.forecastTimeLabel()).joinToString(" or ").ifBlank { "Not available" }
}
private fun bestSurfWindow(c: ActivityWeatherContext): String {
    if (c.marineHours.isEmpty()) return "Marine data not available for this location"
    val best = c.hours.minByOrNull { hour ->
        val marine = c.marineHours.firstOrNull { it.time.take(13) == hour.startTime.take(13) }
        val wavePenalty = kotlin.math.abs(((marine?.waveHeight ?: 2.0) - 4.0) * 8.0).roundToInt()
        val swellPenalty = if ((marine?.swellPeriod ?: 0.0) >= 8.0) 0 else 12
        val windPenalty = ((hour.windSpeed?.firstNumber() ?: 10.0) * 2.0).roundToInt()
        wavePenalty + swellPenalty + windPenalty + (hour.probabilityOfPrecipitation ?: 30)
    }
    return best?.startTime?.forecastTimeLabel() ?: "Not available"
}
private fun List<HourlyForecast>.pressureTrendLabel(): String {
    val first = firstOrNull()?.pressure ?: return "Not available"
    val last = lastOrNull()?.pressure ?: return "Not available"
    val delta = last - first
    return when {
        delta >= 1.0 -> "Rising"
        delta <= -1.0 -> "Falling"
        else -> "Steady"
    }
}
private fun List<MarineForecast>.matchingMarineRows(hours: List<HourlyForecast>): List<MarineForecast> {
    if (isEmpty() || hours.isEmpty()) return emptyList()
    val keys = hours.map { it.startTime.take(13) }.toSet()
    val matched = filter { it.time.take(13) in keys }
    return matched.ifEmpty {
        val dates = hours.map { it.startTime.take(10) }.toSet()
        filter { it.time.take(10) in dates }
    }
}
private fun List<MarineForecast>.tideStatus(): String {
    val rows = filter { it.tideHeight != null }
    if (rows.size < 2) return "Not available"
    val first = rows.first().tideHeight ?: return "Not available"
    val last = rows.last().tideHeight ?: return "Not available"
    return when {
        last - first > 0.2 -> "Rising tide"
        first - last > 0.2 -> "Falling tide"
        else -> "Steady tide"
    }
}
private fun Double.directionLabel(): String {
    val normalized = ((this % 360.0) + 360.0) % 360.0
    val labels = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    return labels[((normalized + 22.5) / 45.0).toInt() % labels.size]
}
private fun Double.round1(): String = String.format(Locale.US, "%.1f", this)
private fun gameSportDetailItems(c: ActivityWeatherContext): List<ActivityDetailItem> {
    val heat = heatIndex(c.highTemp?.toDouble(), c.avgHumidity)
    val wet = (c.rainChance ?: 0) >= 45
    return listOf(
        ActivityDetailItem("Best time of day to play", bestActivityTime(c, preferCool = true)),
        ActivityDetailItem("Weather comfort level", when {
            c.severeAlert || c.stormRisk -> "Unsafe"
            heat >= 95 -> "Hot and uncomfortable"
            (c.highTemp ?: 0) in 55..85 -> "Comfortable"
            else -> "Fair"
        }),
        ActivityDetailItem("Rain/storm risk", if (c.severeAlert || c.stormRisk) "High / unsafe" else c.rainChance?.let { "$it%" } ?: "Not available"),
        ActivityDetailItem("Wind impact", when {
            (c.wind ?: 0.0) >= 25 -> "High impact"
            (c.wind ?: 0.0) >= 15 -> "Moderate impact"
            else -> "Low impact"
        }),
        ActivityDetailItem("Heat/UV caution", if (heat >= 95 || (c.uv ?: 0.0) >= 8.0) "Use heat/UV caution" else "No major heat/UV signal"),
        ActivityDetailItem("Air quality caution", c.aqi?.let { if (it > 100) "AQI $it: limit exertion" else "AQI $it" } ?: "Not available"),
        ActivityDetailItem("Field/ground wetness", if (wet) "Possible wet/slippery fields or courts" else "No strong wet-ground signal"),
        ActivityDetailItem("Soccer/Baseball/Cricket", if (wet || c.stormRisk) "Reduce score for wet fields or storms" else "Playable with normal caution"),
        ActivityDetailItem("Basketball/Tennis/Pickleball", if (wet || (c.wind ?: 0.0) >= 18) "Watch wet courts or wind" else "Playable"),
        ActivityDetailItem("Golf", if (c.stormRisk || (c.wind ?: 0.0) >= 20) "Thunderstorm/wind concern" else "Playable"),
        ActivityDetailItem("Kids playground/backyard games", if (heat >= 95 || c.stormRisk || wet || (c.aqi ?: 0) > 100) "Use caution" else "Good general conditions")
    )
}
private fun <T> List<T>.chartLabels(label: (T) -> String): List<String> {
    if (isEmpty()) return emptyList()
    if (size == 1) return listOf(label(first()))
    return listOf(label(first()), label(this[size / 2]), label(last()))
}
private fun AlertType.color(): Color = when (this) {
    AlertType.Advisory -> Palette.Forecast
    AlertType.Watch -> Palette.Watch
    AlertType.Warning -> Palette.Warning
    AlertType.Emergency -> Color(0xFF7B1FA2)
}
private fun String.eventAccentColor(): Color {
    val value = lowercase(Locale.US)
    return when {
        "rain" in value || "precip" in value || "storm" in value -> Palette.Forecast
        "wind" in value -> Palette.History
        "hot" in value || "high" in value || "warm" in value -> Palette.Watch
        "cold" in value || "low" in value || "freeze" in value -> Color(0xFF4D8EC8)
        else -> Palette.History
    }
}
private fun WeatherBundle.farmDashboard(cropProfile: String = "General"): FarmDashboard {
    val history24 = hourly.takeLast(24)
    val next24 = hourlyForecast.take(24)
    val next72 = hourlyForecast.take(72)
    val last24Rain = history24.sumOf { it.precipitation ?: 0.0 }
    val last7Rain = daily.sumOf { it.totalPrecipitation }
    val next24RainChance = next24.mapNotNull { it.probabilityOfPrecipitation }.maxOrNull() ?: 0
    val next72RainChance = next72.mapNotNull { it.probabilityOfPrecipitation }.maxOrNull() ?: 0
    val lowTemp = next24.mapNotNull { it.temperature }.minOrNull()
    val freezingHours = next24.count { (it.temperature ?: 99) <= 32 }
    val freezeAlert = alerts.any { it.event.contains("freeze", true) || it.event.contains("frost", true) }
    val frostRisk = when {
        freezeAlert || freezingHours >= 3 || (lowTemp ?: 99) <= 30 -> 90
        freezingHours > 0 || (lowTemp ?: 99) <= 36 -> 65
        (lowTemp ?: 99) <= 40 -> 35
        else -> 10
    }
    val frost = FarmMetric(
        status = frostRisk.status(),
        value = lowTemp?.let { "${it}°F low" } ?: "--",
        detail = if (frostRisk >= 65) "Possible frost/freeze risk. ${freezingHours} forecast hours at or below 32°F. Cover sensitive crops or delay planting." else "No near-term freeze signal from the loaded hourly forecast.",
        color = frostRisk.riskColor(),
        risk = frostRisk
    )

    val rainRisk = when {
        last24Rain >= 1.0 || next24RainChance >= 70 -> 80
        last7Rain >= 2.0 || next72RainChance >= 60 -> 60
        next72RainChance <= 20 && last24Rain < 0.1 -> 20
        else -> 40
    }
    val dryWindow = next72.takeWhile { (it.probabilityOfPrecipitation ?: 0) < 25 }.size
    val rain = FarmMetric(
        status = rainRisk.status(),
        value = "${last24Rain.round2()} in / ${last7Rain.round2()} in",
        detail = "Rainfall: last 24h / 7d. Highest rain chance: ${next24RainChance}% next 24h, ${next72RainChance}% next 72h. Rain-free field window about $dryWindow hours.",
        color = rainRisk.riskColor(),
        risk = rainRisk
    )

    val soilRisk = when {
        last7Rain >= 2.0 -> 70
        last7Rain <= 0.15 && (next24.mapNotNull { it.temperature }.maxOrNull() ?: 70) >= 85 -> 60
        else -> 30
    }
    val soil = FarmMetric(
        status = soilRisk.status(),
        value = soilRisk.soilValue(),
        detail = "Estimated from rainfall and temperature. Add soil temperature/moisture API or sensor data later for 2-inch and 4-inch readings.",
        color = soilRisk.riskColor(),
        risk = soilRisk
    )

    val etEstimate = estimateEt(next24, last24Rain)
    val irrigationRisk = when {
        next24RainChance >= 50 -> 20
        last7Rain < 0.25 && etEstimate >= 0.16 -> 75
        last7Rain < 0.5 -> 55
        else -> 30
    }
    val irrigation = FarmMetric(
        status = irrigationRisk.status(),
        value = "${etEstimate.round2()} in ET",
        detail = if (next24RainChance >= 50) "Rain expected soon. Consider delaying irrigation." else "Estimated daily crop water loss from temperature, humidity, wind, and recent rain. OpenET integration would improve this.",
        color = irrigationRisk.riskColor(),
        risk = irrigationRisk
    )

    val gddBase = cropProfile.gddBase()
    val gddValue = daily.takeLast(7).sumOf { (((it.high ?: gddBase) + (it.low ?: gddBase)) / 2.0 - gddBase).coerceAtLeast(0.0) }
    val gdd = FarmMetric(
        status = "Track",
        value = "${gddValue.roundToInt()} GDD",
        detail = "Base-${gddBase.roundToInt()} growing degree days for $cropProfile from the last 7 daily summaries. Planting-date crop tracking can be added later.",
        color = Palette.History,
        risk = 20
    )

    val sprayHours = next24.count { hour ->
        val wind = hour.windSpeed?.firstNumber() ?: 99.0
        val rainChance = hour.probabilityOfPrecipitation ?: 100
        val temp = hour.temperature ?: 0
        wind in 3.0..12.0 && rainChance <= 20 && temp in 45..88
    }
    val sprayRisk = when {
        sprayHours >= 6 -> 15
        sprayHours >= 2 -> 45
        else -> 80
    }
    val spray = FarmMetric(
        status = sprayRisk.status(),
        value = "$sprayHours good hrs",
        detail = "Spray window estimate uses wind, rain chance, and temperature. Avoid spraying when wind is high, gusty, or toward sensitive areas.",
        color = sprayRisk.riskColor(),
        risk = sprayRisk
    )

    val maxHeatIndex = next24.map { heatIndex(it.temperature?.toDouble(), it.relativeHumidity) }.maxOrNull()
    val heatRisk = when {
        (maxHeatIndex ?: 0.0) >= 100 -> 85
        (maxHeatIndex ?: 0.0) >= 90 -> 60
        else -> 20
    }
    val heat = FarmMetric(
        status = heatRisk.status(),
        value = maxHeatIndex?.roundToInt()?.let { "$it°F HI" } ?: "--",
        detail = "Heat index / livestock THI estimate from temperature and humidity. Provide water, shade, and night cooling checks when elevated.",
        color = heatRisk.riskColor(),
        risk = heatRisk
    )

    val alertText = alerts.joinToString(" ") { "${it.event} ${it.instruction}" }.lowercase(Locale.US)
    val forecastText = (forecast.joinToString(" ") { it.shortForecast } + " " + hourlyForecast.take(48).joinToString(" ") { it.shortForecast }).lowercase(Locale.US)
    val spcRisk = spcOutlooks.maxOfOrNull { it.riskScore() } ?: 0
    val spcDetail = spcOutlooks.maxByOrNull { it.riskScore() }
    val severeRisk = when {
        alerts.any { it.type == AlertType.Warning || it.type == AlertType.Emergency } -> 90
        spcRisk >= 85 -> 85
        listOf("hail", "tornado", "severe", "flash flood", "damaging wind").any { it in alertText || it in forecastText } -> 75
        spcRisk >= 65 -> 65
        "thunder" in forecastText -> 55
        spcRisk >= 40 -> 45
        else -> 20
    }
    val severe = FarmMetric(
        severeRisk.status(),
        severeRisk.severeValue(),
        buildList {
            add("Farm impact view of NWS alerts, forecast wording, and SPC Day 1-3 convective outlooks.")
            spcDetail?.let { add("Highest SPC signal: ${it.day} ${it.riskCategory.titleCaseRisk()}.") }
            add("Watch for hail, lightning, tornado, damaging wind, heavy rain, and flooding.")
        }.joinToString(" "),
        severeRisk.riskColor(),
        severeRisk
    )

    val droughtRisk = when {
        last7Rain < 0.1 && next72RainChance < 30 -> 75
        last7Rain < 0.5 -> 50
        else -> 20
    }
    val drought = FarmMetric(droughtRisk.status(), droughtRisk.droughtValue(), "Estimated from 7-day rainfall and 72-hour rain chances. U.S. Drought Monitor integration would add official drought level.", droughtRisk.riskColor(), droughtRisk)

    val minHumidity = next24.mapNotNull { it.relativeHumidity }.minOrNull()
    val maxWind = next24.mapNotNull { it.windSpeed?.firstNumber() }.maxOrNull()
    val fireRisk = when {
        alerts.any { it.event.contains("Red Flag", true) } || ((minHumidity ?: 100) <= 25 && (maxWind ?: 0.0) >= 18) -> 85
        (minHumidity ?: 100) <= 35 && (maxWind ?: 0.0) >= 12 -> 55
        else -> 20
    }
    val fire = FarmMetric(fireRisk.status(), minHumidity?.let { "$it% RH" } ?: "--", "Burn risk from low humidity, wind, recent rain, and red flag alerts. Avoid open burning when elevated.", fireRisk.riskColor(), fireRisk)

    val diseaseRisk = when {
        last24Rain > 0.25 && (next24.mapNotNull { it.relativeHumidity }.averageOrNull() ?: 0.0) >= 80 -> 75
        last7Rain > 1.0 -> 55
        else -> 25
    }
    val disease = FarmMetric(diseaseRisk.status(), diseaseRisk.diseaseValue(), "Fungal disease pressure estimate from rain, humidity, and temperature. Crop-specific models can be added later.", diseaseRisk.riskColor(), diseaseRisk)

    val pestRisk = when {
        gddValue >= 120 && (next24.mapNotNull { it.temperature }.maxOrNull() ?: 0) >= 80 -> 65
        gddValue >= 60 -> 45
        else -> 20
    }
    val pest = FarmMetric(pestRisk.status(), pestRisk.pestValue(), "Pest pressure estimate from GDD and warm/humid patterns. Premium crop-specific pest models can build on this.", pestRisk.riskColor(), pestRisk)

    val dryingHours = next72.count {
        (it.probabilityOfPrecipitation ?: 100) <= 20 && (it.relativeHumidity ?: 100) <= 70 && (it.windSpeed?.firstNumber() ?: 0.0) >= 4
    }
    val harvestRisk = when {
        dryingHours >= 18 -> 15
        dryingHours >= 8 -> 45
        else -> 70
    }
    val harvest = FarmMetric(harvestRisk.status(), "$dryingHours drying hrs", "Hay, grain, and harvest drying estimate from rain-free hours, humidity, wind, and forecast wording.", harvestRisk.riskColor(), harvestRisk)

    val smokeRisk = if ("smoke" in alertText || "air quality" in alertText || "smoke" in forecastText) 70 else 20
    val air = FarmMetric(smokeRisk.status(), if (smokeRisk >= 60) "Smoke/AQ signal" else "No AQ alert", "Uses NWS alert/forecast text only. Add AQI/smoke API for worker and livestock exposure guidance.", smokeRisk.riskColor(), smokeRisk)

    val clearDayHours = next24.count { it.shortForecast.contains("sun", true) || it.shortForecast.contains("clear", true) }
    val solarRisk = if (clearDayHours >= 6) 15 else 40
    val solar = FarmMetric(solarRisk.status(), "$clearDayHours bright hrs", "Sunlight estimate from hourly forecast wording. NASA POWER solar radiation can improve greenhouse, drying, and crop growth modeling.", solarRisk.riskColor(), solarRisk)

    val metrics = listOf(frost, rain, soil, irrigation, spray, heat, severe, drought, fire, disease, pest, harvest)
    val averageRisk = metrics.map { it.risk }.averageOrNull()?.roundToInt() ?: 40
    val score = (100 - averageRisk).coerceIn(0, 100)
    val rating = when {
        score >= 75 -> "Good"
        score >= 55 -> "Caution"
        else -> "Risky"
    }
    val actions = buildList {
        cropProfile.cropAction()?.let { add(it) }
        if (frost.risk >= 60) add("Protect sensitive crops from frost/freeze tonight.")
        if (rain.risk >= 60) add("Delay field traffic; watch ponding, erosion, and compaction.")
        if (spray.risk <= 35) add("Spray window looks favorable; verify label limits and local drift risk.")
        if (irrigation.risk >= 60) add("Irrigation may be needed soon unless rain develops.")
        if (heat.risk >= 60) add("Plan worker/livestock water, shade, and rest breaks.")
        if (severe.risk >= 60) add("Secure equipment, covers, livestock, and high-value crops.")
        if (isEmpty()) add("General farm conditions look workable; keep checking hourly windows.")
    }.take(4)

    return FarmDashboard(score, rating, "Based on $cropProfile profile, loaded forecast, alerts, and recent history.", score.riskColor().let { if (score >= 75) Palette.History else if (score >= 55) Palette.Forecast else Palette.Warning }, actions, frost, rain, soil, irrigation, gdd, spray, heat, severe, drought, fire, disease, pest, harvest, air, solar)
}
private fun WeatherBundle.workWindows(cropProfile: String): List<WorkWindow> {
    return hourlyForecast.take(72).map { hour ->
        val wind = hour.windSpeed?.firstNumber()
        val rain = hour.probabilityOfPrecipitation
        val humidity = hour.relativeHumidity
        val temp = hour.temperature
        val daylight = hour.isDaylight ?: true
        val reasons = mutableListOf<String>()
        var score = 72

        when {
            wind == null -> reasons += "wind unavailable"
            wind in 3.0..12.0 -> { score += 12; reasons += "spray wind" }
            wind <= 18.0 -> { score += 4; reasons += "workable wind" }
            else -> { score -= 20; reasons += "wind concern" }
        }
        when {
            rain == null -> reasons += "rain chance unavailable"
            rain <= 15 -> { score += 12; reasons += "dry window" }
            rain <= 35 -> { score += 3; reasons += "some rain risk" }
            else -> { score -= 22; reasons += "rain likely" }
        }
        when {
            humidity == null -> reasons += "humidity unavailable"
            humidity <= 70 -> { score += 7; reasons += "drying air" }
            humidity >= 88 -> { score -= 10; reasons += "slow drying" }
        }
        when {
            temp == null -> reasons += "temp unavailable"
            temp in cropProfile.workTempRange() -> { score += 8; reasons += "crop-friendly temp" }
            temp <= 36 || temp >= 95 -> { score -= 14; reasons += "temperature stress" }
        }
        if (!daylight) {
            score -= 6
            reasons += "night work"
        }
        if (alerts.any { it.type == AlertType.Warning || it.type == AlertType.Emergency }) {
            score -= 25
            reasons += "active warning"
        }
        val bounded = score.coerceIn(0, 100)
        WorkWindow(
            label = runCatching { OffsetDateTime.parse(hour.startTime).format(DateTimeFormatter.ofPattern("EEE h a", Locale.US)) }.getOrDefault(hour.startTime.take(16).replace("T", " ")),
            score = bounded,
            rating = when {
                bounded >= 82 -> "Excellent"
                bounded >= 68 -> "Good"
                bounded >= 52 -> "Caution"
                else -> "Poor"
            },
            reasons = reasons.distinct().take(4)
        )
    }.sortedByDescending { it.score }
}
private fun shareFarmReport(context: Context, bundle: WeatherBundle, farm: FarmDashboard, cropProfile: String, notes: List<FarmNote>) {
    val windows = bundle.workWindows(cropProfile).take(3)
    val spc = bundle.spcOutlooks.maxByOrNull { it.riskScore() }
    val report = buildString {
        appendLine("FarmerCast weekly farm report")
        appendLine(bundle.location.name)
        appendLine("Crop profile: $cropProfile")
        appendLine("Farm score: ${farm.score} (${farm.rating})")
        appendLine("Rain total: ${bundle.summary.precipitation} in")
        appendLine("Top wind: ${bundle.summary.strongestWind?.round() ?: "--"} mph")
        appendLine("SPC: ${spc?.let { "${it.day} ${it.riskCategory.titleCaseRisk()}" } ?: "Unavailable"}")
        appendLine()
        appendLine("Best actions:")
        farm.actions.forEach { appendLine("- $it") }
        appendLine()
        appendLine("Best field windows:")
        windows.forEach { appendLine("- ${it.label}: ${it.rating} (${it.score})") }
        if (notes.isNotEmpty()) {
            appendLine()
            appendLine("Recent notes:")
            notes.takeLast(5).forEach { appendLine("- ${it.date}: ${it.text}") }
        }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "FarmerCast weekly farm report")
        putExtra(Intent.EXTRA_TEXT, report)
    }
    context.startActivity(Intent.createChooser(intent, "Share farm report"))
}
private fun String.gddBase(): Double = when (this) {
    "Wheat", "Hay", "Pasture" -> 40.0
    "Orchard" -> 45.0
    else -> 50.0
}
private fun String.workTempRange(): IntRange = when (this) {
    "Hay" -> 55..92
    "Vegetables" -> 50..88
    "Orchard" -> 45..90
    "Pasture" -> 40..88
    else -> 45..92
}
private fun String.cropAction(): String? = when (this) {
    "Hay" -> "Prioritize long dry windows for cutting, raking, and baling."
    "Corn" -> "Track heat, wind, and GDD for stress and growth-stage decisions."
    "Soybeans" -> "Watch humidity and leaf wetness patterns for disease pressure."
    "Wheat" -> "Use dry, breezy windows for harvest and grain drying checks."
    "Vegetables" -> "Protect sensitive crops from frost, heat, and high wind."
    "Orchard" -> "Monitor frost, wind, and disease pressure for spray timing."
    "Pasture" -> "Watch heat stress, rainfall recovery, and grazing conditions."
    else -> null
}
private fun Int.status(): String = when {
    this >= 75 -> "High"
    this >= 50 -> "Watch"
    this >= 30 -> "Low"
    else -> "Good"
}
private fun Int.riskColor(): Color = when {
    this >= 75 -> Palette.Warning
    this >= 50 -> Palette.Forecast
    else -> Palette.History
}
private fun Int.workWindowColor(): Color = when {
    this >= 82 -> Palette.History
    this >= 68 -> Color(0xFF5F9E3F)
    this >= 52 -> Palette.Forecast
    else -> Palette.Warning
}
private fun Int.soilValue(): String = when {
    this >= 70 -> "Too wet"
    this >= 55 -> "Dry watch"
    else -> "Workable"
}
private fun Int.severeValue(): String = when {
    this >= 75 -> "Farm impact likely"
    this >= 50 -> "Storm watch"
    else -> "Low signal"
}
private fun SpcOutlook.riskScore(): Int = when (riskCategory.uppercase(Locale.US)) {
    "HIGH" -> 95
    "MODERATE" -> 85
    "ENHANCED" -> 70
    "SLIGHT" -> 55
    "MARGINAL" -> 40
    "GENERAL" -> 25
    else -> 10
}
private fun SpcOutlook.riskColor(): Color = when (riskCategory.uppercase(Locale.US)) {
    "HIGH", "MODERATE" -> Palette.Warning
    "ENHANCED", "SLIGHT" -> Palette.Forecast
    "MARGINAL" -> Palette.Watch
    else -> Palette.History
}
private fun String.titleCaseRisk(): String {
    if (isBlank()) return "Unavailable"
    if (equals("No organized severe risk", ignoreCase = true)) return this
    return lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
}
private fun Int.droughtValue(): String = when {
    this >= 75 -> "Dry / deficit"
    this >= 50 -> "Dry watch"
    else -> "Near normal"
}
private fun Int.diseaseValue(): String = when {
    this >= 75 -> "Fungal risk"
    this >= 50 -> "Monitor"
    else -> "Lower risk"
}
private fun Int.pestValue(): String = when {
    this >= 60 -> "Active"
    this >= 40 -> "Emerging"
    else -> "Low"
}
private fun <T : Number> List<T>.averageOrNull(): Double? = if (isEmpty()) null else map { it.toDouble() }.average()
private fun Double.round2(): Double = (this * 100.0).roundToInt() / 100.0
private fun String.firstNumber(): Double? = Regex("""\d+(\.\d+)?""").find(this)?.value?.toDoubleOrNull()
private fun estimateEt(hours: List<HourlyForecast>, recentRain: Double): Double {
    val avgTemp = hours.mapNotNull { it.temperature }.averageOrNull() ?: 70.0
    val avgHumidity = hours.mapNotNull { it.relativeHumidity }.averageOrNull() ?: 60.0
    val avgWind = hours.mapNotNull { it.windSpeed?.firstNumber() }.averageOrNull() ?: 5.0
    val estimate = 0.08 + ((avgTemp - 60.0).coerceAtLeast(0.0) * 0.004) + (avgWind * 0.006) - ((avgHumidity - 50.0).coerceAtLeast(0.0) * 0.001)
    return (estimate - recentRain * 0.03).coerceIn(0.02, 0.35)
}
private fun heatIndex(temp: Double?, humidity: Int?): Double {
    val t = temp ?: return 0.0
    val rh = humidity?.toDouble() ?: return t
    if (t < 80.0) return t
    return -42.379 + 2.04901523 * t + 10.14333127 * rh - 0.22475541 * t * rh - 0.00683783 * t * t - 0.05481717 * rh * rh + 0.00122874 * t * t * rh + 0.00085282 * t * rh * rh - 0.00000199 * t * t * rh * rh
}
private fun FishingScore.scoreColor(): Color = when {
    score >= 80 -> Palette.History
    score >= 68 -> Color(0xFF5F9E3F)
    score >= 52 -> Palette.Forecast
    else -> Palette.Warning
}

private fun loadGpsLocation(
    context: Context,
    onLocation: (WeatherLocation) -> Unit,
    onMessage: (String, Boolean) -> Unit
) {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    val location = providers.firstNotNullOfOrNull { provider ->
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
    }
    if (location == null) {
        onMessage("Current location is not available yet. Open Maps once or search manually.", true)
    } else {
        onLocation(
            WeatherLocation(
                name = currentLocationName(context, location.latitude, location.longitude),
                latitude = location.latitude,
                longitude = location.longitude,
                source = "Device location"
            )
        )
    }
}

@Suppress("DEPRECATION")
private fun currentLocationName(context: Context, latitude: Double, longitude: Double): String {
    val address = runCatching {
        Geocoder(context, Locale.US).getFromLocation(latitude, longitude, 1)?.firstOrNull()
    }.getOrNull()
    val city = address?.locality ?: address?.subAdminArea ?: address?.adminArea
    val region = address?.adminArea
    return listOf(city, region)
        .filter { !it.isNullOrBlank() }
        .distinct()
        .joinToString(", ")
        .ifBlank { "Current location" }
}

private fun String.openedAtLabel(): String =
    runCatching {
        "Opened ${OffsetDateTime.parse(this).format(DateTimeFormatter.ofPattern("EEE, MMM d 'at' h:mm a", Locale.US))}"
    }.getOrDefault("Opened ${java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEE, MMM d 'at' h:mm a", Locale.US))}")
