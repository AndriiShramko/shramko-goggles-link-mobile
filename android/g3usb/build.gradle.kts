// Shramko Goggles Link Mobile - the Goggles 3 USB identity handshake (pure Kotlin/JVM).
//
// The phone route's first step on the cable to DJI Goggles 3 (stage M3.3, docs/tasks/g3-usb-handshake.md,
// the first step of the #11 chain): the phone reads the goggles' identity over their DUML bulk interface,
// read-only, one packet. No Android types in the protocol code and every USB call goes behind a small
// interface of our own (open / claim / bulk out / bulk in / close), so the logic is tested on the JVM with
// a fake device and the UsbManager adapter + debug screen + the maintainer's live run are deferred.
// The DUML library (android/duml, PR #23) is compiled into this module's source set so the handshake and
// its tests share one classpath; duml stays a standalone module for its own tests - the same structure
// android/transport uses for android/guard. A Gradle composite build is the cleaner long-term structure
// once the app shell wires this in.
plugins {
    kotlin("jvm") version "1.9.24"
}

repositories {
    mavenCentral()
}

sourceSets {
    main {
        kotlin.srcDir("src/main/kotlin")
        kotlin.srcDir("../duml/src/main/kotlin")
    }
}

dependencies {
    // JUnit 4: the module is pure JVM, so the tests need no Android instrumentation.
    testImplementation("junit:junit:4.13.2")
}