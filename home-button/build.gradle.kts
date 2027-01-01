import com.android.build.api.variant.impl.VariantOutputImpl

plugins {
    id("com.android.application")
}

android {
    namespace = "com.onehappydaemon.tv.homebutton"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.onehappydaemon.tv.homebutton"
        minSdk = 21
        targetSdk = 34
        versionCode = 8
        versionName = "1.2.5"
        resourceConfigurations += listOf("en", "ru")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            (output as VariantOutputImpl).outputFileName.set(
                output.versionName.map { version -> "daemon-tv-home-$version-release.apk" }
            )
        }
    }
}
