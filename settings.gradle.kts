pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories {
        google()
        // Google's copy of Maven Central, tried first: Maven Central itself often answers CI
        // with "429 Too Many Requests". Anything not copied yet still comes from Maven Central.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "FileAgent"
include(":shared", ":androidApp", ":desktopApp")
