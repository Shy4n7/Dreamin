plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Backend base URL. Defaults to the host machine as seen from the Android emulator.
// Override per build type without code changes, e.g. in ~/.gradle/gradle.properties:
//   dreamin.apiBaseUrl=https://api.example.com/        (all builds)
//   dreamin.debugApiBaseUrl=http://192.168.1.20:8080/  (debug builds only, e.g. a LAN server)
val apiBaseUrl = (project.findProperty("dreamin.apiBaseUrl") as String?) ?: "http://10.0.2.2:8080/"
val debugApiBaseUrl = (project.findProperty("dreamin.debugApiBaseUrl") as String?) ?: apiBaseUrl
val auddToken = (project.findProperty("dreamin.auddToken") as String?) ?: "test"

// Release signing. Without any settings the release build is signed with this computer's debug
// key, so it installs over an existing debug install and keeps all app data (same signature).
// To use a dedicated key instead, add these to ~/.gradle/gradle.properties. Switching keys means
// uninstalling the old app first, which deletes its playlists and history, so do it only once.
//   dreamin.signing.storeFile=C:/Users/you/keys/dreamin.jks
//   dreamin.signing.storePassword=...
//   dreamin.signing.keyAlias=dreamin
//   dreamin.signing.keyPassword=...
val releaseStoreFile = (project.findProperty("dreamin.signing.storeFile") as String?)
    ?.takeIf { it.isNotBlank() }
    ?.let { file(it) }

android {
    namespace = "com.shyan.dreamin"
    compileSdk = 35

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = project.findProperty("dreamin.signing.storePassword") as String?
                keyAlias = project.findProperty("dreamin.signing.keyAlias") as String?
                keyPassword = project.findProperty("dreamin.signing.keyPassword") as String?
            }
        }
    }

    defaultConfig {
        applicationId = "com.shyan.dreamin"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        // The version of the release this code belongs to, so the app can tell when a newer one is out.
        versionName = rootProject.file("release/VERSION").readText().trim()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        // AudD key for song recognition. "test" is AudD's shared demo key and runs out quickly;
        // set dreamin.auddToken in ~/.gradle/gradle.properties (not in the repo) for real use.
        buildConfigField("String", "AUDD_API_TOKEN", "\"$auddToken\"")
    }

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"$debugApiBaseUrl\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Release is the build to use day to day: R8 and the baseline profile only apply here,
            // and Compose runs noticeably faster than in a debuggable build.
            signingConfig = if (releaseStoreFile != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
        arg("room.incremental", "true")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("robolectric.pixelCopyRenderMode", "hardware"); it.maxHeapSize = "3g"; it.testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.navigation:navigation-compose:2.8.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("com.google.guava:guava:33.0.0-android")
    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // High-Performance Glassmorphism & Fast Rendering
    implementation("dev.chrisbanes.haze:haze:1.3.1")
    implementation("dev.chrisbanes.haze:haze-materials:1.3.1")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // Unit testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation(kotlin("test"))
    testImplementation("io.mockk:mockk:1.13.12")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
