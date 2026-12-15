// Root build file for -PcoreOnly (see settings.gradle.kts): only the plain Kotlin plugins.
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
