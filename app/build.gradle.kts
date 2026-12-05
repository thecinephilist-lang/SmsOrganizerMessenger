import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.smsorganizer"
    compileSdk = 36 // Bump compileSdk/targetSdk to whatever Play currently requires for new releases.

    defaultConfig {
        applicationId = "app.smsorganizer"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    flavorDimensions += "dist"
    productFlavors {
        // Play Store build: default-SMS-handler role only, NO internet permission (API providers are compiled out of reach).
        create("play") { dimension = "dist"; buildConfigField("boolean", "READ_ONLY_MODE", "false"); buildConfigField("boolean", "REMOTE_AI", "false") }
        // Sideload / F-Droid build: read-only mode, and INTERNET (see src/full/AndroidManifest.xml) for AI providers you configure.
        create("full") { dimension = "dist"; applicationIdSuffix = ".full"; buildConfigField("boolean", "READ_ONLY_MODE", "true"); buildConfigField("boolean", "REMOTE_AI", "true") }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.11.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.work:work-runtime-ktx:2.10.5")

    // On-device LLM runtime (the engine behind Google AI Edge Gallery). Runs fully offline with a model file you import.
    // Pinned (0.20.1 is built with Kotlin 2.4 metadata, hence the Kotlin 2.4 toolchain). Never use "latest.release": it broke the build once.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.1")

    testImplementation("junit:junit:4.13.2")
    // Deliberately absent: any networking, analytics or crash-reporting SDK.
}
