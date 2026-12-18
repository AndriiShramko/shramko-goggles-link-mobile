// Shramko Goggles Link Mobile - Goggles 3 DUML protocol library (pure Kotlin/JVM).
//
// No Android types, no UsbManager, no sockets: this module is the packet builder and the send
// gate only, so its JVM tests run on any computer (docs/tasks/g3-duml-kotlin.md). The Kotlin
// Gradle plugin is pinned to the version in the warm local Gradle cache; CI resolves the same
// coordinates from the plugin portal / Maven Central.
plugins {
    kotlin("jvm") version "1.9.24"
}

repositories {
    mavenCentral()
}

dependencies {
    // JUnit 4: the module is pure JVM, so the tests need no Android instrumentation.
    testImplementation("junit:junit:4.13.2")
}