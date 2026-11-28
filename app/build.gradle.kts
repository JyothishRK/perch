plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.androidx.baselineprofile)
}

// Env first (CI), then Gradle properties (~/.gradle/gradle.properties locally). Never committed.
fun secret(name: String): String? =
    providers.environmentVariable(name).orElse(providers.gradleProperty(name)).orNull

// M6: the version comes from the tag. CI sets PERCH_VERSION_NAME from vMAJOR.MINOR.PATCH;
// versionCode = MAJOR*10000 + MINOR*100 + PATCH unless PERCH_VERSION_CODE overrides it.
val perchVersionName = secret("PERCH_VERSION_NAME") ?: "3.0.1-dev"
val perchVersionCode = secret("PERCH_VERSION_CODE")?.toInt() ?: run {
    val (major, minor, patch) = Regex("""^(\d+)\.(\d+)\.(\d+)""").find(perchVersionName)?.destructured
        ?: throw GradleException("PERCH_VERSION_NAME '$perchVersionName' must start with MAJOR.MINOR.PATCH")
    major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt()
}

// M1: release is signed with the upload key, never the debug key. Without a keystore it builds
// unsigned (app-release-unsigned.apk); -Pperch.requireSigning=true (tag builds) makes that an error.
val keystorePath = secret("PERCH_STORE_FILE") ?: "${System.getProperty("user.home")}/.android-keys/perch-upload.jks"
val hasKeystore = file(keystorePath).isFile
val requireSigning = secret("perch.requireSigning").toBoolean()
val signingProblems = (listOf("PERCH_STORE_PASSWORD", "PERCH_KEY_ALIAS", "PERCH_KEY_PASSWORD").filter { secret(it) == null } +
    listOfNotNull("a keystore at $keystorePath".takeUnless { hasKeystore }))
    .takeIf { (hasKeystore || requireSigning) && it.isNotEmpty() }
// Checked only when a release variant is built, so debug builds never need the passwords.
tasks.matching { it.name in setOf("preFullReleaseBuild", "preLiteReleaseBuild") }.configureEach {
    doFirst {
        if (signingProblems != null) throw GradleException("Release signing is missing: ${signingProblems.joinToString()}. See README > Release signing.")
        if (!hasKeystore) logger.warn("Perch: no keystore at $keystorePath, the release APK will be unsigned.")
    }
}

android {
    namespace = "com.perch.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.perch.app"
        minSdk = 29
        targetSdk = 37
        versionCode = perchVersionCode
        versionName = perchVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Lite drops the notification listener (and so the Music page). In some countries Play Protect blocks
    // browser installs of any app that declares one; see README > Install.
    flavorDimensions += "edition"
    productFlavors {
        create("full") { dimension = "edition" }
        create("lite") {
            dimension = "edition"
            versionNameSuffix = "-lite"
        }
    }
    signingConfigs {
        if (hasKeystore) create("release") {
            storeFile = file(keystorePath)
            storePassword = secret("PERCH_STORE_PASSWORD")
            keyAlias = secret("PERCH_KEY_ALIAS")
            keyPassword = secret("PERCH_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { compose = true }
    testOptions.unitTests.isIncludeAndroidResources = true // Robolectric Compose tests (T-23, T-24)
    lint {
        // One :app:lint covers every module. Existing warnings are frozen in the baseline; new ones fail.
        checkDependencies = true
        warningsAsErrors = true
        baseline = file("lint-baseline.xml")
        sarifReport = true
        // Version nags are Dependabot's job, not a build failure.
        disable += listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":core"))
    implementation(project(":feature-clock"))
    implementation(project(":feature-timer"))
    implementation(project(":feature-media"))
    implementation(project(":feature-claude"))
    implementation(project(":feature-photos"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen) // UX14
    implementation(libs.androidx.profileinstaller) // installs the baseline profile on first run
    "baselineProfile"(project(":baselineprofile"))

    implementation(libs.hilt.android) // Hilt plugin requires a direct dependency
    ksp(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.tooling)

    androidTestImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    debugImplementation(libs.compose.ui.test.manifest)
}
