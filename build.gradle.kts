// Plugins are declared here once (apply false) so every module shares one classloader and version.
// -PcoreOnly builds use build-core.gradle.kts instead, which never touches Google's Maven repository.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}
