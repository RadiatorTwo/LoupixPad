// AGP 9 compiles Kotlin itself, so there is no org.jetbrains.kotlin.android plugin here. The
// classpath entry lifts AGP's bundled Kotlin to the version the Compose compiler plugin uses.
buildscript {
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
