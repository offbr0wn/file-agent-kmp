plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    // The Android side of this module (AGP 9's Kotlin Multiplatform library plugin).
    // Add iosArm64() etc. later if you go cross-platform.
    android {
        namespace = "dev.fileagent.shared"
        compileSdk = 36
        minSdk = 29
        // Runs commonTest on the computer: ./gradlew :shared:testAndroidHostTest
        withHostTest {}
    }

    // The Mac and Windows app (:desktopApp).
    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            api(libs.coroutines.core)
            api(libs.serialization.json)
            api(libs.ktor.client.core)
            api(libs.lifecycle.viewmodel) // MviViewModel, the base of every screen
        }
        // Code for the phone and the computer alike: both run on the JVM, so both have java.io.
        val jvmSharedMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                api(libs.ktor.client.okhttp)
                // SMB client for NAS shares
                implementation(libs.smbj)
                // Android has this built in; a computer gets it below.
                compileOnly(libs.org.json)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        getByName("desktopMain") {
            dependsOn(jvmSharedMain)
            dependencies { implementation(libs.org.json) }
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
    jvmToolchain(17)
}

// A failed test says why in the log: on a Mac or Windows PC in the cloud, that is all there is to go by.
tasks.withType<Test>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
