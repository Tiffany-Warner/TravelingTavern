import com.android.build.api.variant.HostTestBuilder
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
        versionCode = 197
        versionName = "1.16.16"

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
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests {
            // The UI tests need the app's texts and theme
            isIncludeAndroidResources = true
            all { test ->
                // They draw whole screens, so they need more memory than Gradle's 512 MB. Two processes
                // side by side, not more: each can take the whole 2 GB
                test.maxHeapSize = "2g"
                test.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 2)
            }
        }
    }
    lint {
        // A text, picture or other resource that nothing uses any more fails the build
        error += "UnusedResources"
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

/**
 * Copies the UI tests of `androidTest` into the unit tests, which run them with Robolectric, without
 * an emulator. A copy, because Android Studio can't have one folder in two test source sets.
 */
abstract class CopyUiTestsTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val uiTests: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().asFile
        target.deleteRecursively()
        uiTests.get().asFile.copyRecursively(target)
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

        variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.let { unitTest ->
            val copyUiTests = tasks.register<CopyUiTestsTask>(
                "copy${variant.name.replaceFirstChar { it.uppercase() }}UiTests"
            ) {
                uiTests.set(layout.projectDirectory.dir("src/androidTest/java"))
            }
            unitTest.sources.kotlin?.addGeneratedSourceDirectory(copyUiTests, CopyUiTestsTask::outputDir)
        }
    }
}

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

    // The UI tests of androidTest, run as unit tests
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.espresso.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.navigation.testing)

    // Instrumented tests
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.navigation.testing)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}