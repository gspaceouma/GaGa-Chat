plugins {
    id("gaga.android.application")
    id("gaga.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

// A developer must never accidentally generate a production release with
// Firebase Messaging/Crashlytics silently disabled. Debug & Gradle sync can
// still run without credentials; the release pipeline requires the public
// google-services.json that CI generates with ci/prepare.py.
val requiresFirebaseForRelease = gradle.startParameter.taskNames.any { task ->
    task.contains("release", ignoreCase = true) ||
        task.equals("assemble", ignoreCase = true) ||
        task.endsWith(":assemble") ||
        task.equals("bundle", ignoreCase = true) ||
        task.endsWith(":bundle")
}
if (requiresFirebaseForRelease && !file("google-services.json").isFile) {
    throw GradleException(
        "GaGa production Android release is missing app/google-services.json. " +
        "Run python3 android-native/ci/prepare.py using the verified public configuration; " +
        "never substitute a Firebase Admin SDK service-account JSON."
    )
}

// Apply Google Services only when the Firebase Android config is present.
// This keeps source control secret-free while ensuring production builds do not
// silently ship an FCM dependency that was never initialized.
if (file("google-services.json").exists()) {
    pluginManager.apply("com.google.gms.google-services")
    // The Crashlytics Gradle plugin MUST be applied whenever the Crashlytics
    // SDK (firebase-crashlytics-ktx) is on the runtime classpath. Without it
    // the SDK throws at startup inside FirebaseInitProvider:
    //   "The Crashlytics build ID is missing..."
    // which crashes the whole process before any UI is shown.
    pluginManager.apply("com.google.firebase.crashlytics")
} else {
    logger.warn("[gaga] google-services.json is missing: FCM push/incoming-call notifications will be unavailable in this build.")
}

android {
    namespace = "app.gagachat"

    defaultConfig {
        applicationId = "gagachat.app"
        versionCode = 92
        versionName = "2.11.1"

        // LiveKit ships its WebRTC native libraries for the two ABIs every real
        // Android phone uses (64-bit and 32-bit ARM). Restricting the set keeps
        // the APK small and avoids shipping x86 emulator binaries.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // Release signing (PDF §11 — signing key kept in a secure CI/release
    // process, never committed). Values are read from local.properties or the
    // environment so the repo stays secret-free. If they are absent the release
    // build is left unsigned (useful for CI dry runs).
    signingConfigs {
        create("release") {
            val storePath = providers.gradleProperty("GAGA_RELEASE_STORE_FILE")
                .orElse(providers.environmentVariable("GAGA_RELEASE_STORE_FILE"))
                .orNull
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = providers.gradleProperty("GAGA_RELEASE_STORE_PASSWORD")
                    .orElse(providers.environmentVariable("GAGA_RELEASE_STORE_PASSWORD"))
                    .orNull
                keyAlias = providers.gradleProperty("GAGA_RELEASE_KEY_ALIAS")
                    .orElse(providers.environmentVariable("GAGA_RELEASE_KEY_ALIAS"))
                    .orNull
                keyPassword = providers.gradleProperty("GAGA_RELEASE_KEY_PASSWORD")
                    .orElse(providers.environmentVariable("GAGA_RELEASE_KEY_PASSWORD"))
                    .orNull
            }
            // Sign with all schemes for maximum device/installer compatibility.
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
        release {
            // Obfuscate production app code; native/reflection integrations retain
            // their explicit keep rules. Validate startup and calls before rollout.
            // Escape hatch for low-memory build boxes: R8 needs >3.5 GB RSS for
            // the full GaGa graph (LiveKit + Firebase + material-icons-extended)
            // and is OOM-killed on a 4 GB machine. CI and release owners build
            // with shrinking ON; `-PgagaSkipMinify=true` produces an unshrunk
            // but otherwise identical, signed release for constrained hosts.
            val skipMinify = providers.gradleProperty("gagaSkipMinify").orNull == "true"
            isMinifyEnabled = !skipMinify
            // Resource shrinking runs a second R8 pass over resources. It is on
            // by default; constrained build machines can disable it with
            // -PgagaShrinkResources=false to halve peak R8 memory.
            isShrinkResources = !skipMinify &&
                providers.gradleProperty("gagaShrinkResources").orNull != "false"
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Attach the release signing config only when a keystore is present.
            signingConfig = signingConfigs.findByName("release")
                ?.takeIf { it.storeFile != null }
            // Baseline profile is consumed from the :baselineprofile module.
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // Opt-in direct-download APK; CI builds the Play bundle normally first.
        // AGP sets extractNativeLibs consistently. Native ELF alignment is still
        // required; installed size grows because Android extracts the libraries.
        jniLibs.useLegacyPackaging = providers.gradleProperty("gagaCompactApk").orNull == "true"
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "META-INF/DEPENDENCIES",
            "META-INF/LICENSE*",
            "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
        )
    }

    // The app applies the user's language at runtime (LocaleHelper.wrap via
    // attachBaseContext), so per-language resource splits must be disabled in the
    // App Bundle. Otherwise Play would strip non-default languages from the base
    // APK and the in-app language picker would fall back to English. Lint flags
    // this as AppBundleLocaleChanges.
    bundle {
        language {
            enableSplit = false
        }
    }
}

dependencies {
    // Core
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":core:ui"))
    // Firebase Hybrid transport (auth bridge + Firestore/RTDB mirror).
    implementation(project(":core:firebase"))

    // Features
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:auth"))
    implementation(project(":feature:home"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:contacts"))
    implementation(project(":feature:people"))
    implementation(project(":feature:groups"))
    implementation(project(":feature:qr"))
    implementation(project(":feature:wallet"))
    implementation(project(":feature:calls"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:settings"))

    // Sync / background
    implementation(project(":sync:outbox"))
    implementation(project(":sync:workers"))

    // AndroidX
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.profileinstaller)

    // Compose (the app module hosts the Compose UI directly)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Hilt navigation (hiltViewModel() in the root composable)
    implementation(libs.hilt.navigation.compose)

    // WorkManager + Hilt integration. The AndroidX Hilt compiler (which generates
    // the @HiltWorker assisted factories) is provided by the `gaga.android.hilt`
    // convention plugin, so it is not declared again here.
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)

    // Firebase push (PDF §8). Requires google-services.json to initialize.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    // Firebase Analytics is intentionally NOT included: no code calls
    // FirebaseAnalytics, and the SDK auto-merges com.google.android.gms.permission.AD_ID
    // and starts background event collection. GaGa shows no ads, so dropping it keeps
    // the Play Data Safety declaration accurate and avoids an unnecessary advertising-ID
    // permission. Crashlytics does not depend on Analytics.
    implementation(libs.firebase.crashlytics)

    // Serialization for deep-link payloads
    implementation(libs.kotlinx.serialization.json)

    // Coil image loading (app-level ImageLoader registers the video-frame
    // decoder so video message thumbnails render real frames).
    implementation(libs.coil.compose)
    implementation(libs.coil.video)
    implementation(libs.coil.gif)
    // OkHttp is used to customise Coil's HTTP client (identifying User-Agent for
    // third-party basemap tiles + shared connection pool).
    implementation(libs.okhttp)

    // LiveKit Android SDK — WebRTC media transport for 1:1 audio/video calls.
    implementation(libs.livekit.android)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
}


// Mapping and native-symbol files reveal source identifiers. Candidate builds
// retain them locally; uploading them to the private Firebase project requires
// an explicit release-owner opt-in.
val uploadPrivateCrashlyticsArtifacts = providers
    .gradleProperty("gagaUploadCrashlyticsArtifacts")
    .orElse("false")
tasks.configureEach {
    if (name.startsWith("uploadCrashlytics")) {
        enabled = uploadPrivateCrashlyticsArtifacts.get() == "true"
    }
}
