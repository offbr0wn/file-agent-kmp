import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

// File Agent for Mac and Windows.
//   Try it:     ./gradlew :desktopApp:run
//   Make a dmg: ./gradlew :desktopApp:packageDmg   (on a Mac)
//   Make an exe: ./gradlew :desktopApp:packageExe  (on Windows)
kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.components.resources)
    implementation(libs.coroutines.swing) // Dispatchers.Main on a computer
    implementation(libs.jna.platform) // Windows: where Downloads really is, and the title bar's colour

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
    testImplementation(compose.uiTest)
}

// A failed test says why in the log: on a Mac or Windows PC in the cloud, that is all there is to go by.
tasks.withType<Test>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

compose.resources { packageOfResClass = "dev.fileagent.desktop.res" }

compose.desktop {
    application {
        mainClass = "dev.fileagent.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Exe)
            packageName = "File Agent"
            // A dmg's version can't start with 0. Windows only replaces an older version, so each release counts up.
            packageVersion = "1.0.${System.getenv("DESKTOP_BUILD") ?: "0"}"
            description = "Tidies your files. Nothing moves until you say yes."
            // The parts of Java the app needs. ./gradlew :desktopApp:suggestRuntimeModules lists them.
            modules("java.instrument", "java.management", "java.naming", "java.security.jgss", "java.sql", "jdk.unsupported")
            // The crypto TLS needs isn't found by that list.
            modules("jdk.crypto.ec")
            macOS {
                bundleID = "dev.fileagent.desktop"
                iconFile.set(project.file("icons/icon.icns"))
                // What the Mac shows when it asks the person about each folder.
                val why = "File Agent shows the files here and tidies them. Nothing moves until you say yes."
                infoPlist {
                    extraKeysRawXml = listOf("Downloads", "Desktop", "Documents", "RemovableVolumes", "NetworkVolumes").joinToString("") {
                        "<key>NS${it}${if ("Volumes" in it) "" else "Folder"}UsageDescription</key><string>$why</string>"
                    }
                }
            }
            windows {
                iconFile.set(project.file("icons/icon.ico"))
                menu = true
                shortcut = true
                perUserInstall = true
                // Never change this: Windows uses it to replace the old version when updating.
                upgradeUuid = "7b7c6b0e-6d0f-4b41-9d0c-2f3a51f0c9e4"
            }
        }
    }
}
