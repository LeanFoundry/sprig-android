import java.time.Duration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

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
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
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
