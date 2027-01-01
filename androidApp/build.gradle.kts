plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.sentry)
}

/**
 * A CI environment variable, else a gradle.properties value. GitHub Actions passes an unset
 * repository variable as an empty string, so a blank variable must not hide the property.
 */
fun envOrProperty(env: String, property: String): String =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: (project.findProperty(property)?.toString() ?: "")

android {
    namespace = "dev.fileagent.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        // Sign in with Google: the Web client ID from Google Cloud (not a secret). Empty = sign-in off.
        buildConfigField(
            "String",
            "GOOGLE_WEB_CLIENT_ID",
            "\"${envOrProperty("GOOGLE_WEB_CLIENT_ID", "googleWebClientId")}\"",
        )
        // Crash reports (Sentry). The DSN only lets the app send reports, so it is not a secret.
        // A SENTRY_DSN repository variable wins, else sentryDsn in gradle.properties. Empty = off.
        buildConfigField(
            "String",
            "SENTRY_DSN",
            "\"${envOrProperty("SENTRY_DSN", "sentryDsn")}\"",
        )
        applicationId = "dev.fileagent.app"
        minSdk = 29 // Android 10 uses legacy storage, Android 11+ uses All-files access
        targetSdk = 36
        // The CI build number is the version, so the app can tell when a newer build exists.
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "1.0.$build"
        // Modern phones are all 64-bit ARM. Shipping only that keeps the download small.
        ndk { abiFilters += "arm64-v8a" }
    }
    // Two versions of the app:
    // - github: the APK on GitHub releases. Updates itself, takes card payments in-app with Stripe.
    // - play: Google Play. Play updates it, payments go through Google Play Billing.
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "true")
            buildConfigField("String", "STORE", "\"github\"")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("String", "STORE", "\"play\"")
        }
    }
    // Fixed debug key (decoded by CI from debug.keystore.b64) so every build can
    // update the app already on the phone. Falls back to the normal debug key locally.
    signingConfigs {
        // Play upload key (decoded by CI from PLAY_UPLOAD_KEYSTORE_B64). Google re-signs the app
        // with its own key, so this one only proves an upload came from us.
        create("upload") {
            val ks = file("upload.keystore")
            if (ks.exists()) {
                storeFile = ks
                storePassword = System.getenv("PLAY_UPLOAD_PASSWORD") ?: ""
                keyAlias = "upload"
                keyPassword = System.getenv("PLAY_UPLOAD_PASSWORD") ?: ""
            }
        }
        getByName("debug") {
            val ks = file("debug.keystore")
            if (ks.exists()) {
                storeFile = ks
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }
    // People get the release build: it can't be attached to with a debugger to read app data.
    // It is signed with the same fixed key, so it updates over earlier builds.
    buildTypes {
        release {
            // Signing is set per version below. A build-type key would win over them.
            // R8 shrinks and obfuscates the code. Play flags apps whose code isn't obfuscated, and
            // it makes the download smaller. Keep rules for libraries that need them are in
            // proguard-rules.pro. The mapping file goes to Play with each upload so crashes stay readable.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Puts native symbol tables in the bundle so Play can read crashes in native code.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
    }
    // GitHub version: the fixed key, so updates install over earlier builds.
    // Play version: the Play upload key when CI has it (else the same fixed key, for testing).
    productFlavors.getByName("github").signingConfig = signingConfigs.getByName("debug")
    productFlavors.getByName("play").signingConfig =
        signingConfigs.getByName(if (file("upload.keystore").exists()) "upload" else "debug")
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    // Screenshot tests run on the computer (Robolectric), no phone needed.
    testOptions { unitTests { isIncludeAndroidResources = true } }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            // Duplicate metadata from the SMB library's crypto dependencies.
            excludes += setOf(
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/INDEX.LIST",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

// Lists, sets, maps and files handed to the UI are never changed afterwards, so screen parts
// given an equal one can skip redrawing.
composeCompiler { stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf")) }

// Screenshot tests: the approved pictures live in the repo, so a change in looks shows up in review.
// ./gradlew recordRoborazziGithubDebug saves new ones, verifyRoborazziGithubDebug compares.
roborazzi { outputDir.set(file("src/test/snapshots")) }

dependencies {
    implementation(libs.smbj)
    implementation(libs.litertlm) // on-phone AI
    implementation(libs.smbj.rpc)
    implementation(project(":shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.backdrop)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.work.runtime)
    implementation(libs.splashscreen) // animated splash on app start
    implementation(libs.profileinstaller) // installs baseline-prof.txt so the app starts fast
    implementation(libs.credentials) // Sign in with Google
    implementation(libs.googleid)
    implementation(libs.credentials.play)
    implementation(libs.coroutines.core)
    implementation(libs.sentry.android.core) // crash reports
    implementation(libs.sentry.android.ndk) // crashes in native code (on-phone AI)
    "playImplementation"(libs.billing) // Google Play Billing, Play version only
    "playImplementation"(libs.app.update) // Google Play in-app updates, Play version only
    "playImplementation"(libs.play.review) // Google Play's rating card, Play version only
    "githubImplementation"(libs.stripe) // Stripe payment sheet, GitHub version only

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.work.testing)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

// Robolectric normally downloads its Android image from Maven Central in the middle of a test
// run, with no retries, so a busy Maven Central failed the tests. Gradle fetches it instead
// (with retries, and kept in the Gradle cache), and Robolectric runs offline from that copy.
val robolectricAndroidAll: Configuration by configurations.creating
dependencies { robolectricAndroidAll(libs.robolectric.android.all) }
val robolectricJarsDir = layout.buildDirectory.dir("robolectric-jars")
val copyRobolectricJars by tasks.registering(Sync::class) {
    from(robolectricAndroidAll)
    into(robolectricJarsDir)
}
tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricJars)
    inputs.files(robolectricAndroidAll).withNormalizer(ClasspathNormalizer::class)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJarsDir.get().asFile.absolutePath)
}

// Sends each release build's R8 mapping to Sentry, so crash reports show real class names and
// lines. The upload runs only when the SENTRY_AUTH_TOKEN secret is set (CI); local builds skip it.
// Everything else the plugin can do is off: it must not add SDKs, read source files or wrap
// file and network calls (that would put file names into reports).
val sentryToken = System.getenv("SENTRY_AUTH_TOKEN")?.takeIf { it.isNotBlank() }
sentry {
    org.set("trueload")
    projectName.set("file-agent-android")
    authToken.set(sentryToken)
    ignoredBuildTypes.set(setOf("debug"))
    includeProguardMapping.set(true)
    autoUploadProguardMapping.set(sentryToken != null)
    uploadNativeSymbols.set(false)
    includeNativeSources.set(false)
    includeSourceContext.set(false)
    includeDependenciesReport.set(false)
    telemetry.set(false)
    autoInstallation { enabled.set(false) }
    tracingInstrumentation { enabled.set(false) }
}
