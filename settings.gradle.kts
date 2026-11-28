pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Perch"
include(":app", ":core", ":feature-clock", ":feature-timer", ":feature-media", ":feature-claude", ":feature-photos", ":baselineprofile")
