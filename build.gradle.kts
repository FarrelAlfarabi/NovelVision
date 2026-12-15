// Plugins are declared here once (apply false) so every module uses the same versions.
// The Android plugins resolve from Google's Maven repository, which -PcoreOnly builds never touch.
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
