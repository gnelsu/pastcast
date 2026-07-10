# FarmerCast Android

FarmerCast Android is a native Android Studio project for the weather-history app. It is written in Kotlin with Jetpack Compose so the app can be edited directly in Android Studio.

## Open in Android Studio

1. Open Android Studio.
2. Choose **File > Open**.
3. Select this folder:

   `C:\Users\hp\Documents\Codex\2026-06-19\files-mentioned-by-the-user-create\outputs\pastcast-android`

4. Let Gradle sync.
5. Run the `app` configuration on an emulator or Android device.

## What the app includes

- Native Home / location search screen
- Current-location lookup using Android runtime location permission and last known device location
- Native Weather Dashboard
- Past 7 Days summary
- Hourly History with chart and metric tabs
- Next 7 Days forecast
- Hourly Forecast detail from the NWS hourly forecast endpoint
- Fishing Forecast with daily favorability and hourly fishing windows
- Alerts & Warnings with severity badges
- Locations tab for selecting saved U.S. locations
- Native ad insertion slots between list rows, including past dates, hourly history, future dates, hourly forecast, alerts, and fishing forecast
- Settings
- Data Sources / Disclaimer
- Real network service layer, not a WebView wrapper
- Local cache using `SharedPreferences`
- Offline fallback to the last loaded bundle
- Unit tests for daily summaries and date/weather-change calculations

## Real data sources

- Open-Meteo Geocoding plus ZIP lookup for city and ZIP searches
- U.S. Census Geocoder as a full-address fallback
- National Weather Service API for forecast and active alerts
- Open-Meteo Historical Weather API for past hourly history in the MVP
- Open-Meteo Forecast API as a fallback when NWS hourly forecast is unavailable

The NWS API requests set a `User-Agent` in `WeatherApiService.kt`. Replace the default contact value with your own app/support contact before release.

## Permissions

The manifest includes:

- `INTERNET`
- `ACCESS_COARSE_LOCATION`
- `ACCESS_FINE_LOCATION`

The app requests runtime location permission from the Home screen and uses the last known GPS/network location when available. For production-grade live GPS updates, swap the built-in `LocationManager` helper for Google Play Services Fused Location Provider.

## NOAA/NCEI token note

Do not put NOAA/NCEI API tokens in the Android app. If you add NOAA/NCEI station observations later, keep the token on a small backend proxy and return normalized `HourlyWeather` data to the app.

## AppLovin native ads

`MainActivity.kt` includes a `NativeAdSlot(placement: String)` component and inserts it between:

- Past 7 Days date cards
- Next 7 Days forecast cards
- Hourly History rows
- Hourly Forecast rows
- Alert rows
- Fishing Forecast daily and hourly rows

The AppLovin SDK and requested mediation adapter dependencies are in `app/build.gradle.kts`.

AppLovin identifiers are centralized in:

`app/src/main/res/values/ads.xml`

Set or verify:

- `applovin_sdk_key`
- `applovin_native_ad_unit_id`
- `google_mobile_ads_application_id` with your production AdMob app ID if you keep the Google mediation adapter enabled

`NativeAdSlot` uses AppLovin MAX `MaxNativeAdLoader`, sets the placement name for each list insertion point, and destroys loaded native ads when the row leaves the screen. It shows a small fallback message only when the ad unit is missing or a native ad does not load.

## Fishing forecast logic

The Fishing Forecast is derived from weather data already loaded by the app. It scores upcoming hours and days using:

- wind speed
- rain chance
- storm wording in the forecast
- temperature comfort
- pressure, when available from the forecast fallback
- low-light morning/evening windows
- active alert severity

This is a weather-based favorability estimate, not a safety or catch guarantee.

## Test

In Android Studio, run:

`app/src/test/java/com/pastcast/weather/WeatherCalculationsTest.kt`

Or from a terminal with Gradle available:

```powershell
.\gradlew test
```

This project does not include a checked-in Gradle wrapper binary, so Android Studio may create or use its own Gradle installation when opened.
