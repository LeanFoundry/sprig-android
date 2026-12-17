import java.time.Duration
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// Release signing: keystore/keystore.properties (gitignored) locally, SPRIG_* environment variables in CI.
// Without either, release builds come out unsigned.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? =
    keystoreProps.getProperty(key) ?: System.getenv(env)?.takeIf { it.isNotEmpty() }
val releaseStoreFile = signingValue("storeFile", "SPRIG_KEYSTORE")?.let { rootProject.file(it) }

android {
    namespace = "app.sprig.browser"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "app.sprig.browser"
        minSdk = 26
        targetSdk = 37
        // CI passes -Psprig.versionName=X.Y.Z from the tag; the code is derived as X*10000 + Y*100 + Z.
        val version = (project.findProperty("sprig.versionName") as String?) ?: "0.1.0"
        versionName = version
        versionCode = version.split(".").map { it.toIntOrNull() ?: 0 }
            .let { (it + listOf(0, 0, 0)).take(3) }
            .let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }
            .coerceAtLeast(1)
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = signingValue("storePassword", "SPRIG_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SPRIG_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SPRIG_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Debug builds are only for testing: x86_64 for the emulator; -PdebugAbi=arm64-v8a for a phone.
            ndk { abiFilters += providers.gradleProperty("debugAbi").getOrElse("x86_64") }
        }
        release {
            isMinifyEnabled = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            ndk { abiFilters += "arm64-v8a" }
        }
    }

    // Compress native libraries (as Fenix does): libxul alone is ~170 MB stored, so this roughly halves
    // the APK download from GitHub, at the cost of extracting the libraries on install.
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.google.material)

    implementation(libs.mozilla.browser.engine.gecko)
    implementation(libs.mozilla.browser.state)
    implementation(libs.mozilla.browser.session.storage)
    implementation(libs.mozilla.browser.storage.sync)
    implementation(libs.mozilla.browser.icons)
    implementation(libs.mozilla.browser.thumbnails)
    implementation(libs.mozilla.browser.errorpages)
    implementation(libs.mozilla.concept.engine)
    implementation(libs.mozilla.concept.storage)
    implementation(libs.mozilla.concept.toolbar)
    implementation(libs.mozilla.concept.fetch)
    implementation(libs.mozilla.feature.tabs)
    implementation(libs.mozilla.feature.session)
    implementation(libs.mozilla.feature.addons)
    implementation(libs.mozilla.feature.downloads)
    implementation(libs.mozilla.feature.prompts)
    implementation(libs.mozilla.feature.sitepermissions)
    implementation(libs.mozilla.feature.search)
    implementation(libs.mozilla.feature.contextmenu)
    implementation(libs.mozilla.feature.app.links)
    implementation(libs.mozilla.feature.media)
    implementation(libs.mozilla.feature.findinpage)
    implementation(libs.mozilla.feature.intent)
    implementation(libs.mozilla.feature.webcompat)
    implementation(libs.mozilla.support.webextensions)
    implementation(libs.mozilla.support.utils)
    implementation(libs.mozilla.support.ktx)
    implementation(libs.mozilla.lib.fetch.httpurlconnection)
    implementation(libs.mozilla.support.appservices)
    implementation(libs.mozilla.support.base)

    testImplementation(libs.junit)
}

// browser-storage-sync pulls standalone Glean; GeckoView ships its own copy.
configurations.configureEach {
    resolutionStrategy.capabilitiesResolution.withCapability("org.mozilla.telemetry:glean-native") {
        val geckoview = candidates.firstOrNull {
            (it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier)?.module?.contains("geckoview") == true
        }
        if (geckoview != null) select(geckoview)
        because("use GeckoView Glean instead of standalone Glean")
    }
}

// Unit tests: one fork with a capped heap and a hard timeout, so a runaway test fails alone.
tasks.withType<Test>().configureEach {
    maxParallelForks = 1
    maxHeapSize = "1g"
    timeout.set(Duration.ofMinutes(10))
}
