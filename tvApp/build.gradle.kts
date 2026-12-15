plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Compile the same journey used by the phone without duplicating its source or artwork.
val prepareJourneySources by tasks.registering(Sync::class) {
    val source = rootProject.file("androidApp/src/main/java/moe/twicestans/anigui/android/ui")
    from(source) {
        include("AniTheme.kt", "RetroWaitAnimation.kt", "RetroSceneMotion.kt", "BackgroundRoller.kt",
            "PlayerStateMachine.kt", "VehicleManager.kt", "WeatherSystem.kt", "JourneyScenery.kt",
            "JourneyCastArt.kt", "JourneyParty.kt", "VehicleArt.kt", "WeatherArt.kt", "JourneyGait.kt")
    }
    from(source) {
        include("JourneyRadio.kt")
        filter { line: String -> line.replace("import moe.twicestans.anigui.android.R", "import moe.twicestans.lumetelatv.R") }
    }
    into(layout.buildDirectory.dir("generated/journey/java/moe/twicestans/anigui/android/ui"))
}
val prepareJourneyAssets by tasks.registering(Sync::class) {
    from(rootProject.file("androidApp/src/main/assets")) {
        include("retro_journey/**", "featured_journey/**", "pop_journey/**", "journey_cast/**", "journey_vehicles/**")
    }
    into(layout.buildDirectory.dir("generated/journey/assets"))
}
val prepareJourneyAudio by tasks.registering(Sync::class) {
    from(rootProject.file("androidApp/src/main/res/raw")) { include("journey_*.wav") }
    into(layout.buildDirectory.dir("generated/journey/res/raw"))
}

val prepareStandaloneSources by tasks.registering(Sync::class) {
    from(rootProject.file("androidApp/src/main/java")) {
        include("**/AniService.kt", "**/AcervoAuthNetwork.kt", "**/AcervoEpisodes.kt",
            "**/CatalogLimits.kt", "**/AnimeDiscovery.kt", "**/AnimeThemes.kt", "**/AcervoArtwork.kt", "**/DebridTokenStore.kt",
            "**/StremioDebrid.kt", "**/TvLibrary.kt", "**/TvSources.kt", "**/TvSelection.kt")
    }
    into(layout.buildDirectory.dir("generated/standalone/java"))
}

android {
    namespace = "moe.twicestans.lumetelatv"
    compileSdk = 36
    defaultConfig {
        applicationId = "moe.twicestans.lumetelatv"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "1.10.0"
    }
    signingConfigs {
        create("lumetelaTv") {
            storeFile = providers.environmentVariable("LUMETELA_UPDATE_KEYSTORE")
                .orElse(providers.environmentVariable("WORKSPACE_ROOT").map { "$it/.lumetela-signing/tv23.keystore" })
                .orNull?.let { file(it) }
            storePassword = providers.environmentVariable("LUMETELA_UPDATE_STORE_PASSWORD").orElse("android").get()
            keyPassword = providers.environmentVariable("LUMETELA_UPDATE_KEY_PASSWORD").orElse("android").get()
            keyAlias = providers.environmentVariable("LUMETELA_UPDATE_KEY_ALIAS").orElse("androiddebugkey").get()
        }
    }
    buildTypes {
        create("preview") {
            initWith(getByName("debug"))
            signingConfig = signingConfigs.getByName("lumetelaTv")
            matchingFallbacks += listOf("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    sourceSets.getByName("main").java.srcDir(rootProject.file("shared/preview"))
    sourceSets.getByName("main").apply {
        java.srcDir(layout.buildDirectory.dir("generated/journey/java"))
        java.srcDir(layout.buildDirectory.dir("generated/standalone/java"))
        assets.srcDir(layout.buildDirectory.dir("generated/journey/assets"))
        res.srcDir(layout.buildDirectory.dir("generated/journey/res"))
    }
}

tasks.named("preBuild") { dependsOn(prepareStandaloneSources, prepareJourneySources, prepareJourneyAssets, prepareJourneyAudio) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250107")
}
