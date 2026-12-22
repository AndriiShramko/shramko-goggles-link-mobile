// Shramko Goggles Link Mobile - the Eyepiece protocol sender (pure Kotlin/JVM).
//
// The Goggles 3 route's Eyepiece wire protocol (stage M3.2, docs/tasks/eyepiece-sender.md): the 8-byte
// 'EP' header, the message builders and the incremental reader, written to match the main project's
// eyepiece-pc/ep_protocol.py and this repository's tools/ep_protocol.py (PR #26) byte for byte. No Android
// types in the protocol code, so the JVM unit tests run on any computer with no phone and no goggles. The
// developer action "Send a test to a PC" and the fake-receiver run need an Android phone with USB
// debugging and are deferred (the PR body says so). The module is self-contained: no guard or transport
// dependency, unlike android/transport (which compiles android/guard into its source set).
plugins {
    kotlin("jvm") version "1.9.24"
}

repositories {
    mavenCentral()
}

sourceSets {
    main {
        kotlin.srcDir("src/main/kotlin")
    }
}

dependencies {
    // JUnit 4: the module is pure JVM, so the tests need no Android instrumentation.
    testImplementation("junit:junit:4.13.2")
}