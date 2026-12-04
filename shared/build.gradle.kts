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

    sourceSets {
        commonMain.dependencies {
            api(libs.coroutines.core)
            api(libs.serialization.json)
            api(libs.ktor.client.core)
        }
        androidMain.dependencies {
            api(libs.ktor.client.okhttp)
            // SMB client for NAS shares
            implementation(libs.smbj)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
    jvmToolchain(17)
}
