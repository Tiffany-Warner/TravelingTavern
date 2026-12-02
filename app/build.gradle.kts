import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// The session lease is bundled from the TravelingTavern-Extension submodule (pinned tag), never
// committed here.
val sessionLeaseScript: File = rootProject.file("extension/session-lease.js")
if (!sessionLeaseScript.isFile) {
    throw GradleException("session-lease.js not found. Run: git submodule update --init")
}
val leaseVersion: String =
    Regex("""const\s+LEASE_VERSION\s*=\s*(\d+)\s*;""").find(sessionLeaseScript.readText())?.groupValues?.get(1)
        ?: throw GradleException("LEASE_VERSION not found in extension/session-lease.js")

// The leaseTest build talks to exactly one server, the test install, read from the gitignored
// local.properties so its address never appears in committed files.
val leaseTestServerUrl: String? = rootProject.file("local.properties").takeIf { it.isFile }
    ?.let { file -> Properties().apply { file.inputStream().use { load(it) } } }
    ?.getProperty("leaseTest.serverUrl")?.trim()?.takeIf { it.isNotEmpty() }

// Release signing reads the gitignored keystore.properties (storeFile, storePassword, keyAlias,
// keyPassword; storeFile relative to the project root). Without it the release APK is built
// unsigned, so CI can still assemble and lint the release variant.
val keystoreProperties: Properties? = rootProject.file("keystore.properties").takeIf { it.isFile }
    ?.let { file -> Properties().apply { file.inputStream().use { load(it) } } }

/** A keystore.properties value; names only the missing key, never a value. */
fun Properties.required(key: String): String =
    getProperty(key)?.takeIf { it.isNotBlank() } ?: throw GradleException("keystore.properties is missing $key")

android {
    namespace = "com.tiffles.travelingtavern"
    compileSdk {
        // Compose BOM 2026.11 needs at least 37.1
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.tiffles.travelingtavern"
        minSdk = 31
        targetSdk = 37
        // See "Versioning" in CLAUDE.md
        versionCode = 74
        versionName = "0.1.46"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // The app checks that its page runs this lease code
        buildConfigField("int", "LEASE_VERSION", leaseVersion)
    }

    signingConfigs {
        keystoreProperties?.let { props ->
            create("release") {
                storeFile = rootProject.file(props.required("storeFile"))
                storePassword = props.required("storePassword")
                keyAlias = props.required("keyAlias")
                keyPassword = props.required("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // Not minified, on purpose: the app is open source, so obfuscation hides nothing, and the
            // release build runs the same code as debug, with no R8 changes to check.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // Installs beside the real app for the lease checklists on the test install
        create("leaseTest") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".leasetest"
            // Empty only when unset, and then packaging fails (checkLeaseTestServerUrl below).
            // A URL has no quotes or backslashes, so it goes into the Java literal as is.
            buildConfigField("String", "LEASE_TEST_SERVER_URL", "\"${leaseTestServerUrl.orEmpty()}\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        // BuildConfig.DEBUG gates WebView debugging
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        // Annotations on constructor properties (Hilt's @ApplicationContext) go to both the
        // parameter and the property, the default in a future Kotlin; this stops the "applied to
        // the value parameter only" warning.
        freeCompilerArgs.add("-Xannotation-default-target=param-property")
    }
}

/** Copies the submodule's session-lease.js into generated assets, served as `web/session-lease.js`. */
abstract class CopySessionLeaseTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val leaseScript: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val webDir = outputDir.get().asFile.resolve("web")
        webDir.deleteRecursively()
        webDir.mkdirs()
        leaseScript.get().asFile.copyTo(webDir.resolve("session-lease.js"), overwrite = true)
    }
}

androidComponents {
    onVariants { variant ->
        val copyTask = tasks.register<CopySessionLeaseTask>(
            "copy${variant.name.replaceFirstChar { it.uppercase() }}SessionLease"
        ) {
            leaseScript.set(sessionLeaseScript)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(copyTask, CopySessionLeaseTask::outputDir)
    }
}

// Fails only when a leaseTest APK is packaged, so unit tests and lint of that variant still
// run without local.properties (CI).
val checkLeaseTestServerUrl = tasks.register("checkLeaseTestServerUrl") {
    val url = leaseTestServerUrl
    doLast {
        if (url == null) {
            throw GradleException("Set leaseTest.serverUrl in local.properties to the test install's URL")
        }
    }
}
tasks.matching { it.name == "packageLeaseTest" }.configureEach { dependsOn(checkLeaseTestServerUrl) }

dependencies {
    // AndroidX core + lifecycle
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.navigation.compose)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // WebView, settings, network, images, JSON
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.tink.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.serialization.json)

    // Unit tests
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)

    // Instrumented tests
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.navigation.testing)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}