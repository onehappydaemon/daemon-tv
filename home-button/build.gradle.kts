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
        versionCode = 5
        versionName = "1.2.2"
        resourceConfigurations += listOf("en", "ru")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
