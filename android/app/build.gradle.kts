plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The shared UI in ../ui is the single source of truth. It is copied into the
// build output at build time and served from the app's assets, so the files are
// never duplicated in git (issue #7).
val copyUiAssets = tasks.register<Copy>("copyUiAssets") {
    from(rootProject.file("../ui"))
    into(layout.buildDirectory.dir("generated/ui-assets"))
}

android {
    namespace = "com.shramko.goggleslink.mobile"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.shramko.goggleslink.mobile"
        // minSdk 26: adaptive launcher icons are native from API 26, and keeping
        // the floor here means the icon can be a pure vector drawable with no
        // committed PNG fallback (issue #7 forbids committed binaries).
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/ui-assets"))
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // WebViewAssetLoader serves the ui/ assets over the reserved appassets domain
    // so the page's fetch() of the i18n and ecosystem JSON files works (issue #7).
    implementation("androidx.webkit:webkit:1.12.1")
    // The goggles pick (issue #10) is a pure Kotlin rule with no Android types,
    // so its unit tests run on the JVM (gradle :app:testDebugUnitTest).
    testImplementation("junit:junit:4.13.2")
}

// Make sure the UI is copied before the assets are merged into the APK.
tasks.named("preBuild") {
    dependsOn(copyUiAssets)
}