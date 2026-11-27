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
    //noinspection UseTomlInstead
    testImplementation("org.robolectric:robolectric:4.16.1") // TODO move to catalog
    //noinspection UseTomlInstead
    testImplementation("androidx.test:core:1.7.0") // TODO move to catalog
}
