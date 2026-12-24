// 1.9.6: the source-pack APK — no code, one asset
// (assets/xreader-pack.json, the ProviderPack document),
// signed with the same key as Xreader so the app can
// verify it came from us (StoragePackApk). The user picks
// this file from storage inside Xreader; it is never
// installed as an app itself.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "app.xreader.sourcepack"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    lint {
        checkReleaseBuilds = false
    }

    defaultConfig {
        applicationId = "app.xreader.sourcepack.sources"
        minSdk = 26
        targetSdk = 36
        // Pack version: bump with every pack release. The
        // pack document's own version is what the app
        // compares; keep the two in step.
        versionCode = 1
        versionName = "1"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file(
                "release/xreader-release.jks"
            )
            storePassword = System.getenv("XR_STORE_PASSWORD")
            keyAlias = System.getenv("XR_KEY_ALIAS") ?: "xreader"
            keyPassword = System.getenv("XR_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }
}
