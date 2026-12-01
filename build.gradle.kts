import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.8.2"
}

group = "app.aerie"
version = "1.0.10"

repositories {
    mavenCentral()
    google()
    // JetBrains publishes JediTerm (the terminal emulator used by its IDEs) here, not on Maven Central.
    maven("https://packages.jetbrains.team/maven/p/ij/intellij-dependencies") {
        content {
            includeGroup("org.jetbrains.jediterm")
            includeModule("com.jetbrains", "jbr-api")
        }
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")

    // Terminals: PTYs (ConPTY on Windows, forkpty on macOS) and the VT emulator used by JetBrains IDEs.
    implementation("org.jetbrains.pty4j:pty4j:0.13.10-1")
    implementation("org.jetbrains.jediterm:jediterm-core:3.64")
    // The JetBrains Runtime's API: Aerie's own title bar with the native window buttons (ui/windows/TitleBar.kt).
    implementation("com.jetbrains:jbr-api:17.1.10.1")
    // Already there through pty4j; used directly for macOS notifications posted as Aerie.
    implementation("net.java.dev.jna:jna:5.14.0")
    runtimeOnly("org.slf4j:slf4j-nop:2.0.17")

    testImplementation(kotlin("test"))
}

kotlin {
    // Build and run on the JetBrains Runtime 21 (the JDK IntelliJ ships). Downloaded automatically if missing.
    jvmToolchain {
        languageVersion = JavaLanguageVersion.of(21)
        vendor = JvmVendorSpec.JETBRAINS
    }
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "app.aerie.app.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi)
            packageName = "Aerie"
            // Beyond Compose's defaults: the MCP server (jdk.httpserver), pty4j and JNA (jdk.unsupported, java.instrument).
            modules("java.instrument", "jdk.httpserver", "jdk.unsupported")
            packageVersion = version.toString()
            description = "Terminals and AI agents on an infinite canvas"
            vendor = "Aerie Studio"
            // Icons are drawn by packaging/make-icons.ps1.
            macOS {
                bundleID = "studio.aerie"
                iconFile.set(project.file("packaging/aerie.icns"))
            }
            windows {
                menuGroup = "Aerie"
                upgradeUuid = "6c1f6a8e-2b5d-4c55-9a7e-4f0f6c3a9d21"
                // Installs for all users in Program Files (asks for administrator rights once, when installing).
                perUserInstall = false
                shortcut = true
                iconFile.set(project.file("packaging/aerie.ico"))
            }
        }
    }
}
