plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.weather.advisories"
    compileSdk = 37

    defaultConfig {
        applicationId ="com.weather.advisories"
        minSdk = 26
        targetSdk = 37
        versionCode = 8
        versionName = "2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.android.billingclient:billing-ktx:9.1.0")
    implementation("com.applovin:applovin-sdk:13.6.3")
    implementation("com.applovin.mediation:inmobi-adapter:11.3.0.0")
    implementation("com.applovin.mediation:unityads-adapter:4.19.0.0")
    implementation("com.applovin.mediation:google-adapter:25.4.0.0")
    implementation("com.applovin.mediation:facebook-adapter:6.21.0.0")
    implementation("com.applovin.mediation:bytedance-adapter:8.1.0.4.0")
    implementation("com.applovin.mediation:ironsource-adapter:9.5.0.0.0")
    implementation("com.applovin.mediation:vungle-adapter:7.7.4.0")
    implementation("com.amazon.android:aps-sdk:12.0.0")
    implementation("com.applovin.mediation:amazon-tam-adapter:11.3.1.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
