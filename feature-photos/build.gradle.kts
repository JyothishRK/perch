plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.perch.photos"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core")) // brings Compose, Material 3, Hilt, lifecycle (api)
    implementation(libs.hilt.android) // Hilt plugin requires a direct dependency
    implementation(libs.coil.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json) // JsonElement only, no codegen plugin needed
    implementation(libs.play.services.auth) // AuthorizationClient for the Photos Picker scope
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
}
