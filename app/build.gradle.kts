import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The one place for the version is gradle.properties. 1.2.3 becomes version code 10203.
val appVersion = providers.gradleProperty("appVersion").get()
val appVersionCode = appVersion.split('.').map(String::toInt).let { (major, minor, patch) ->
    major * 10_000 + minor * 100 + patch
}

// The release key lives outside the project. Without it, release builds use the debug key and
// cannot update an app that was installed from a published release.
val signingFile = File(System.getProperty("user.home"), ".android/split-flap/signing.properties")

android {
    namespace = "io.github.nickhartjes.clatterboard"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "io.github.nickhartjes.clatterboard"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
    }

    signingConfigs {
        if (signingFile.exists()) {
            val keys = Properties().apply { signingFile.inputStream().use(::load) }
            create("release") {
                storeFile = file(keys.getProperty("storeFile"))
                storePassword = keys.getProperty("storePassword")
                keyAlias = keys.getProperty("keyAlias")
                keyPassword = keys.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("com.google.zxing:core:3.6.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
}

// `-Plive` runs only the tests that ask the real data services, and never takes their result from a cache.
val live = providers.gradleProperty("live").isPresent
tasks.withType<Test>().configureEach {
    if (live) {
        filter.includeTestsMatching("*.LiveSourcesTest")
        outputs.upToDateWhen { false }
        outputs.cacheIf { false }
        testLogging { events("passed", "failed") }
    } else {
        filter.excludeTestsMatching("*.LiveSourcesTest")
    }
}
