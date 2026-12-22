plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.medram.aurelplayer.core"
    compileSdk = 37
    compileSdkMinor = 1
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    // The server of prepared answers, shared with the app's tests.
    sourceSets.named("test") { kotlin.directories += "../testing" }
}

kotlin { jvmToolchain(17) }

dependencies {
    api(libs.jellyfin.core)
    api(libs.coroutines.android)
    api(libs.okhttp)
    implementation(libs.datastore.preferences)
    // The SDK keeps it to itself, but kept titles are saved in the server's own form.
    implementation(libs.serialization.json)
    // The SDK logs request URLs through SLF4J; a no-op provider keeps an Aurel key out of logcat.
    implementation(libs.slf4j.nop)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
}
