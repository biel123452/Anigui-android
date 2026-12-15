import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Updates to the installed 2.3.0 preview must keep both its package and certificate.
val expectedPreviewCertificate = "646cc873073be96319060a6fda4ca9ebcfaa35de60e5edeaef4031488cce9258"
val previewKeyPath = providers.environmentVariable("LUMETELA_UPDATE_KEYSTORE")
    .orElse(providers.environmentVariable("WORKSPACE_ROOT").map { "$it/.lumetela-signing/tv23.keystore" })
val previewKeyFile = previewKeyPath.orNull?.let { file(it) }
val previewStorePassword = providers.environmentVariable("LUMETELA_UPDATE_STORE_PASSWORD").orElse("android")
val previewKeyPassword = providers.environmentVariable("LUMETELA_UPDATE_KEY_PASSWORD").orElse("android")
val previewAlias = providers.environmentVariable("LUMETELA_UPDATE_KEY_ALIAS").orElse("androiddebugkey")

android {
    namespace = "moe.twicestans.anigui.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "moe.twicestans.anigui.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 60
        versionName = "3.29.1"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64", "armeabi-v7a", "x86")
            isUniversalApk = false
        }
    }

    signingConfigs {
        create("lumetelaUpdate") {
            storeFile = previewKeyFile
            storePassword = previewStorePassword.get()
            keyPassword = previewKeyPassword.get()
            keyAlias = previewAlias.get()
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        create("preview") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            signingConfig = signingConfigs.getByName("lumetelaUpdate")
            applicationIdSuffix = ".tv23"
            versionNameSuffix = "-preview"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    sourceSets.getByName("main").java.srcDir(rootProject.file("shared/preview"))
    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
        jniLibs.useLegacyPackaging = true
    }
}

tasks.matching { it.name == "validateSigningPreview" }.configureEach {
    // Revalidate on every preview build, even when the signing file changed outside Gradle.
    outputs.upToDateWhen { false }
    doFirst {
        val key = previewKeyFile?.takeIf { it.isFile }
            ?: error("Configure LUMETELA_UPDATE_KEYSTORE com a chave da versão 2.3.0. Não gere outra para essa edição.")
        val certificate = KeyStore.getInstance(key, previewStorePassword.get().toCharArray())
            .getCertificate(previewAlias.get()) ?: error("A chave da edição de atualização não foi encontrada.")
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        check(fingerprint == expectedPreviewCertificate) {
            "A chave não corresponde à versão instalada. Use a chave de assinatura da versão 2.3.0."
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    val media3Version = "1.11.1"
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-video:8.1.9")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250107")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
