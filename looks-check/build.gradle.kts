// Plain JVM tool: runs the app's colour engine (Filters.kt) on real photos and
// writes one contact sheet per photo, so every look can be checked by eye in CI.
plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

sourceSets {
    main {
        kotlin {
            srcDir("../app/src/main/java")
            include("com/isaac/cami/Filters.kt", "com/isaac/cami/check/**")
        }
    }
}

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("com.isaac.cami.check.SheetKt")
    applicationDefaultJvmArgs = listOf("-Djava.awt.headless=true")
}
