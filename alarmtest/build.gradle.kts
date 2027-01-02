plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.sjbrown.lineupwatch.alarmtest"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.sjbrown.lineupwatch.alarmtest"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
