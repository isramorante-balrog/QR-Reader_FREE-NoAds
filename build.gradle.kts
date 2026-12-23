buildscript {
    dependencies {
        // AGP trae su propio Kotlin; zxing-cpp necesita uno más nuevo.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
}
