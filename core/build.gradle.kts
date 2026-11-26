plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.perch.core"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
}

kotlin { jvmToolchain(21) }

dependencies {
    // `api` so feature modules get Compose, Hilt and lifecycle by depending on :core alone.
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.androidx.activity.compose)
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.compose.ui.tooling.preview)
    api(libs.androidx.core.ktx)
    api(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.lifecycle.viewmodel.compose)
    api(libs.hilt.android)
    api(libs.hilt.lifecycle.viewmodel.compose)
    api(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
}
