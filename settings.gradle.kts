val coreOnly = providers.gradleProperty("coreOnly").isPresent

pluginManagement {
    repositories {
        if (!providers.gradleProperty("coreOnly").isPresent) google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (!coreOnly) google()
        mavenCentral()
    }
}

rootProject.name = "NovelVision"
if (coreOnly) rootProject.buildFileName = "build-core.gradle.kts"

// :core is plain Kotlin (no Android). It holds all the logic and its tests, and builds
// anywhere Maven Central is reachable. Pass -PcoreOnly to skip the Android app, e.g. in a
// sandbox that cannot reach Google's Maven repository.
include(":core")
if (!coreOnly) {
    include(":app")
}
