// Shramko Goggles Link Mobile - the Integra / Goggles 2 AOA transport (pure Kotlin/JVM).
//
// The phone route's transport (#12): the LogicLink framing, the DUML V2 video packetizer and the session
// that sends only through the guard. No Android types, no UsbManager, no sockets, so the JVM tests run on
// any computer (docs/design/integra-aoa.md). The guard library (android/guard) is compiled into this
// module's source set so the transport and its tests share one classpath; the guard stays a standalone
// module for its own tests. A Gradle composite build (transport depending on guard as a library) is the
// cleaner long-term structure once the app shell wires the transport in.
plugins {
    kotlin("jvm") version "1.9.24"
}

repositories {
    mavenCentral()
}

sourceSets {
    main {
        kotlin.srcDir("src/main/kotlin")
        kotlin.srcDir("../guard/src/main/kotlin")
    }
}

dependencies {
    // JUnit 4: the module is pure JVM, so the tests need no Android instrumentation.
    testImplementation("junit:junit:4.13.2")
}