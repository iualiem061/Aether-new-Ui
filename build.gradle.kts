// Top-level build file. Plugin versions are declared once and applied in the app module.
plugins {
    id("com.android.application") version "9.5.3" apply false
    // org.jetbrains.kotlin.android is no longer used: AGP 9 ships built-in Kotlin.
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
    id("io.github.takahirom.roborazzi") version "1.84.0" apply false
}
