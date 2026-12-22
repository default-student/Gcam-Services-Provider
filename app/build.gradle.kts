plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "de.lukaspieper.gcam.services"
    compileSdk = 36

    defaultConfig {
        minSdk = 19
        targetSdk = 35
        versionCode = 100000010
        versionName = "1.6.1"
    }

    flavorDimensions.add("default")
    productFlavors {
        create("basic") {
            dimension = "default"
            applicationId = "de.lukaspieper.gcam.services"
        }
        create("photos") {
            dimension = "default"
            applicationId = "com.google.android.apps.photos"
        }
        create("photosonly") {
            dimension = "default"
            applicationId = "com.google.android.apps.photos"
        }
    }

    // No benefit outside of Google Play, disabled for IzzyOnDroid
    // https://github.com/lukaspieper/Gcam-Services-Provider/issues/122#issuecomment-1930811074
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// Fork release builds set their own version, see .github/workflows/fork-release.yml.
// Kept apart from defaultConfig above so upstream version bumps merge without conflicts.
android.defaultConfig {
    System.getenv("FORK_VERSION_CODE")?.toIntOrNull()?.let { versionCode = it }
    System.getenv("FORK_VERSION_NAME")?.let { versionName = it }
}
