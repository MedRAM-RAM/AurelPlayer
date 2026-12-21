pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            content { includeGroup("com.google.zxing") }
        }
        mavenCentral()
    }
}

rootProject.name = "AurelPlayer"

include(":app", ":core", ":player")
