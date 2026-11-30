plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
    kotlin("kapt")
    id("com.google.gms.google-services") apply false
}
if (file("google-services.json").exists()) { apply(plugin = "com.google.gms.google-services") }

android {
    namespace = "com.aislebyte.mira"
    compileSdk = 36
    compileSdkMinor = 1
    buildToolsVersion = "36.1.0"
    defaultConfig {
        applicationId = "com.aislebyte.mira"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "COMPETITION_ENGLISH", providers.gradleProperty("competitionEnglish").getOrElse("false").toBooleanStrict().toString())
        // Explicit build-time authorization is required before the app can invoke cloud planning.
        buildConfigField("boolean", "CLOUD_ENABLED", providers.gradleProperty("enableCloud").orNull?.toBooleanStrictOrNull()?.toString() ?: "false")
        buildConfigField("boolean", "GAME_CLOUD_ENABLED", providers.gradleProperty("enableGameCloud").orNull?.toBooleanStrictOrNull()?.toString() ?: "false")
        buildConfigField("boolean", "AVATAR_CLOUD_ENABLED", providers.gradleProperty("enableAvatarCloud").orNull?.toBooleanStrictOrNull()?.toString() ?: "false")
        buildConfigField("String", "AVATAR_CLOUD_MODEL", "\"gemini-nano-banana-2.1\"")
        buildConfigField("String", "CLOUD_MODEL", "\"gemini-3.5-flash-lite\"")
    }
    splits {
        abi {
            isEnable = providers.gradleProperty("splitTestApksByAbi").getOrElse("false").toBooleanStrict()
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    bundle {
        language {
            enableSplit = false
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { unitTests.isReturnDefaultValues = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21) } }
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.room:room-runtime:2.8.3")
    implementation("androidx.room:room-ktx:2.8.3")
    kapt("androidx.room:room-compiler:2.8.3")
    kapt("org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.0")
    implementation("com.google.firebase:firebase-ai:18.2.0")
    implementation("com.google.firebase:firebase-ai-ondevice:16.0.0-beta08")
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:image-labeling:17.0.9")
    implementation("org.opencv:opencv:4.12.0")
    implementation("com.google.firebase:firebase-appcheck-playintegrity:20.1.0")
    debugImplementation("com.google.firebase:firebase-appcheck-debug:20.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.room:room-testing:2.8.3")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
