pluginManagement {
    repositories {
        // Local core-only builds (no Android SDK, no Google Maven access) skip google().
        if (!providers.gradleProperty("coreOnly").isPresent) google()
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        id("com.android.application") version "8.10.1"
        id("org.jetbrains.kotlin.android") version "2.0.21"
        id("org.jetbrains.kotlin.jvm") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21"
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (!providers.gradleProperty("coreOnly").isPresent) google()
        mavenCentral()
    }
}
rootProject.name = "DepthStudio"

// `:core` is plain Kotlin (dive-log parsing, sync, pool timeline, HUD settings) and can be
// built and tested without the Android SDK: ./gradlew -PcoreOnly :core:test
include(":core")
if (!providers.gradleProperty("coreOnly").isPresent) {
    include(":app")
}
