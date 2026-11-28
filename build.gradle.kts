// AGP 9 has built-in Kotlin support, so there is no kotlin-android plugin.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
}

// Supply chain: every resolved configuration is pinned in each module's gradle.lockfile, and every
// artifact's checksum lives in gradle/verification-metadata.xml. After changing a dependency, run:
//   ./gradlew assembleDebug assembleRelease test lint --write-locks --write-verification-metadata sha256
allprojects {
    dependencyLocking { lockAllConfigurations() }
}
buildscript { configurations.classpath { resolutionStrategy.activateDependencyLocking() } }
