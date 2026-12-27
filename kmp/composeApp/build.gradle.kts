import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    jvm("desktop")

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser {
            commonWebpackConfig {
                outputFileName = "composeApp.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        val desktopMain by getting
        val wasmJsMain by getting

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
            implementation("io.ktor:ktor-client-core:3.1.2")
            implementation("io.coil-kt.coil3:coil-compose:3.1.0")
        }

        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation("io.ktor:ktor-client-okhttp:3.1.2")
            implementation("io.coil-kt.coil3:coil-network-okhttp:3.1.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
            implementation("net.java.dev.jna:jna:5.15.0")
            implementation("net.java.dev.jna:jna-platform:5.15.0")
            val fxVer = "21.0.5"
            implementation("org.openjfx:javafx-base:$fxVer:win")
            implementation("org.openjfx:javafx-graphics:$fxVer:win")
            implementation("org.openjfx:javafx-controls:$fxVer:win")
            implementation("org.openjfx:javafx-swing:$fxVer:win")
            implementation("org.openjfx:javafx-web:$fxVer:win")
            implementation("org.openjfx:javafx-media:$fxVer:win")
        }

        wasmJsMain.dependencies {
            implementation("io.ktor:ktor-client-js:3.1.2")
            implementation("io.coil-kt.coil3:coil-network-ktor3:3.1.0")
            implementation("org.jetbrains.kotlinx:kotlinx-browser:0.3")
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.prosperity.soundtrack.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "Localised Soundtrack"
            packageVersion = "1.0.0"
            description = "Localised Soundtrack by Prosperity.Music"
            vendor = "Prosperity.Music"
            includeAllModules = true

            windows {
                menuGroup = "Prosperity Music"
                shortcut = true
            }
        }
    }
}
