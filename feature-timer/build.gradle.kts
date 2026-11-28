plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.perch.timer"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
    testOptions.unitTests.isIncludeAndroidResources = true // Robolectric (T-01..T-03, T-20)
}

kotlin { jvmToolchain(21) }

// C14: exported schemas are checked in, so each version bump has a reviewable diff and migration tests can use them.
room { schemaDirectory("$projectDir/schemas") }

dependencies {
    implementation(project(":core")) // brings Compose, Material 3, Hilt, lifecycle (api)
    implementation(libs.hilt.android) // Hilt plugin requires a direct dependency
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.activity.compose) // RingingActivity.setContent, permission launcher
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4) // T-21, T-22: Compose UI tests on the JVM
    debugImplementation(libs.compose.ui.test.manifest)
}
