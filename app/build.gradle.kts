import com.android.build.api.variant.impl.VariantOutputImpl

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.onehappydaemon.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.onehappydaemon.tv"
        minSdk = 21
        targetSdk = 34
        versionCode = 6
        versionName = "1.0.5"
        resourceConfigurations += listOf("en", "ru")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (project.hasProperty("localSign")) {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    bundle {
        language {
            // Keep Russian available even when the device uses English.
            enableSplit = false
        }
    }

    // Omit dependency metadata from the APK and bundle.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

androidComponents {
    onVariants { variant ->
        val variantName = variant.name
        variant.outputs.forEach { output ->
            // AGP 8.5 exposes the APK filename only on its implementation.
            (output as VariantOutputImpl).outputFileName.set(
                output.versionName.map { version -> "daemon-tv-$version-$variantName.apk" }
            )
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.annotation:annotation:1.8.2")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // Applies the bundled baseline profile (src/main/baseline-prof.txt) so the
    // startup + scroll paths are AOT-compiled on first run instead of JIT'd —
    // the big cold-start "screen shows but not smooth yet" win.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.1")
    // Video wallpaper playback — plays Apple .mov aerials that MediaPlayer can't
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    // HTTPS data source for built-in aerial wallpapers.
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
}
