import com.android.build.api.variant.FilterConfiguration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.parcelize)
}

val appVersionCode = 33
val appVersionName = "2.10.1"

android {
    namespace = "com.medram.aurelplayer"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.medram.aurelplayer"
        minSdk = 24
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        // A fixed, public debug key kept in the repository so every build installs over the last one.
        named("debug") {
            storeFile = file("aurel-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        named("debug") { signingConfig = signingConfigs.getByName("debug") }
        named("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // The Jellyfin SDK reads dates with java.time, which Android has only from 8.0 on; many TV boxes are older.
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Whole pages are drawn with real pictures; Gradle's 512 MB is not enough for that.
        unitTests.all {
            it.maxHeapSize = "2g"
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 3)
        }
    }

    sourceSets.named("test") { kotlin.directories += "../testing" }

    packaging {
        jniLibs.pickFirsts += "**/libc++_shared.so"
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin { jvmToolchain(17) }

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val abi = output.filters.firstOrNull { it.filterType == FilterConfiguration.FilterType.ABI }?.identifier ?: "universal"
            (output as? com.android.build.api.variant.impl.VariantOutputImpl)?.outputFileName?.set("AurelPlayer-$appVersionName-$abi.apk")
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation("com.google.zxing:core:3.5.3")
    implementation(project(":player"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

// Include Compose assertion details in CI when the test report is only on the runner.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
}
