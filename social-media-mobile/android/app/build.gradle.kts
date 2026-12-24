import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    // START: FlutterFire Configuration
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    // END: FlutterFire Configuration
    id("kotlin-android")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// Release signing: android/key.properties (git-ignored) points at the upload
// keystore. See android/key.properties.example for the expected keys.
val keystorePropertiesFile = rootProject.file("key.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    FileInputStream(keystorePropertiesFile).use { keystoreProperties.load(it) }
}

android {
    namespace = "com.example.social_chat_app"
    // Google Play requires targetSdk 36 (Android 16) for new apps and updates
    // from Aug 31, 2026; compileSdk must be at least the targetSdk.
    compileSdk = maxOf(flutter.compileSdkVersion, 36)
    // Use the installed NDK version to avoid mismatches with native plugins
    ndkVersion = "27.0.12077973"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Enable core library desugaring for flutter_local_notifications
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        buildConfig = true // BuildConfig.DEBUG, see DebugLog
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    defaultConfig {
        // The Play Store package name. Must match the existing Play Console app,
        // which already has a bundle uploaded under this name (package names
        // can't change after the first upload). The namespace above stays
        // com.example.social_chat_app: it only names the Kotlin/Java classes
        // and is never shown on Play.
        // google-services.json and firebase_options.dart must have an Android
        // app registered under this ID, or Firebase/FCM won't work.
        applicationId = "com.revolutionmedia.app"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = flutter.minSdkVersion
        targetSdk = 36
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = keystoreProperties.getProperty("storeFile")?.let { file(it) }
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        }
    }

    // Agora video-calling add-ons this app never turns on (lip sync, face tracking,
    // virtual background, spatial audio, voice effects, screen sharing, AV1, ...).
    // They are loaded only when a feature is enabled, so removing them is safe and
    // cuts about 31 MB per phone download. Keep the AI noise/echo filters.
    packaging {
        jniLibs {
            excludes += listOf(
                "lib/*/libagora_lip_sync_extension.so",
                "lib/*/libagora_clear_vision_extension.so",
                "lib/*/libagora_spatial_audio_extension.so",
                "lib/*/libagora_face_capture_extension.so",
                "lib/*/libagora_face_detection_extension.so",
                "lib/*/libagora_segmentation_extension.so",
                "lib/*/libagora_audio_beauty_extension.so",
                "lib/*/libagora_content_inspect_extension.so",
                "lib/*/libagora_video_quality_analyzer_extension.so",
                "lib/*/libagora_video_av1_encoder_extension.so",
                "lib/*/libagora_screen_capture_extension.so",
            )
        }
    }

    buildTypes {
        release {
            // Without key.properties, fall back to the debug key so
            // `flutter run --release` still works locally. Play Console rejects
            // debug-signed bundles, so this can't be uploaded by accident.
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                logger.warn("android/key.properties not found: release build is signed with the DEBUG key and cannot be uploaded to Google Play.")
                signingConfigs.getByName("debug")
            }
        }
    }
}

flutter {
    source = "../.."
}

dependencies {
    // Core library desugaring support
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    implementation("com.google.firebase:firebase-messaging:23.1.5")
}
