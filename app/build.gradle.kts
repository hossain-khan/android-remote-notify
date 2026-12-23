@file:OptIn(DelicateMetroGradleApi::class)

import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension
import dev.zacsweers.metro.gradle.DelicateMetroGradleApi
import org.gradle.api.tasks.testing.Test
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.metro)
    alias(libs.plugins.firebase.crashlytics)
    alias(libs.plugins.google.services)
    alias(libs.plugins.kotlinter)
    alias(libs.plugins.kotlinx.kover)
    alias(libs.plugins.ksp)
}

// Release signing must never silently fall back to the debug keystore. A real release keystore is
// configured via environment variables or Android Studio's injected signing properties; local/CI
// snapshot builds can explicitly opt in to debug signing.
// Read through providers so Gradle records these values as configuration-cache inputs and never reuses
// a cached signing decision after the environment changes.
val envReleaseKeystoreFile = providers.environmentVariable("KEYSTORE_FILE").orNull?.takeIf { it.isNotBlank() }
val envKeystorePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val envKeyAlias = providers.environmentVariable("KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
val envKeyPassword = providers.environmentVariable("KEY_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val injectedStoreFile = providers.gradleProperty("android.injected.signing.store.file").orNull?.takeIf { it.isNotBlank() }
val injectedStorePassword = providers.gradleProperty("android.injected.signing.store.password").orNull?.takeIf { it.isNotBlank() }
val injectedKeyAlias = providers.gradleProperty("android.injected.signing.key.alias").orNull?.takeIf { it.isNotBlank() }
val envAllowDebugSigning = providers.environmentVariable("ALLOW_DEBUG_RELEASE_SIGNING").orNull
val gradleAllowDebugSigning = providers.gradleProperty("allowDebugReleaseSigning").orNull
val allowDebugReleaseSigning =
    envAllowDebugSigning?.equals("true", ignoreCase = true) == true ||
        gradleAllowDebugSigning?.toBoolean() == true

fun validateKeystoreConfig(
    storeFilePath: String,
    storePassword: String?,
    keyAlias: String?,
    storeFileVarName: String,
    passwordVarName: String,
    aliasVarName: String,
): String? {
    val missingCredentials =
        buildList {
            if (storePassword == null) add(passwordVarName)
            if (keyAlias == null) add(aliasVarName)
        }
    val keystoreFile = rootProject.file(storeFilePath)
    return when {
        missingCredentials.isNotEmpty() ->
            "Release signing is misconfigured: ${missingCredentials.joinToString()} must be set " +
                "when $storeFileVarName is set."

        !keystoreFile.exists() ->
            "Release keystore file not found: ${keystoreFile.absolutePath}"

        else -> null
    }
}

val releaseSigningError: String? =
    when {
        injectedStoreFile != null && !providers.gradleProperty("android.injected.signing.key.password").isPresent ->
            "Release signing is misconfigured: android.injected.signing.key.password must be set " +
                "when android.injected.signing.store.file is set."

        injectedStoreFile != null ->
            validateKeystoreConfig(
                storeFilePath = injectedStoreFile,
                storePassword = injectedStorePassword,
                keyAlias = injectedKeyAlias,
                storeFileVarName = "android.injected.signing.store.file",
                passwordVarName = "android.injected.signing.store.password",
                aliasVarName = "android.injected.signing.key.alias",
            )

        envReleaseKeystoreFile != null ->
            validateKeystoreConfig(
                storeFilePath = envReleaseKeystoreFile,
                storePassword = envKeystorePassword,
                keyAlias = envKeyAlias,
                storeFileVarName = "KEYSTORE_FILE",
                passwordVarName = "KEYSTORE_PASSWORD",
                aliasVarName = "KEY_ALIAS",
            )

        allowDebugReleaseSigning -> null

        else ->
            """
            Release signing is not configured. Set KEYSTORE_FILE, KEYSTORE_PASSWORD and KEY_ALIAS
            (and optionally KEY_PASSWORD) to sign a release build with a real keystore,
            or use Android Studio's "Generate Signed App Bundle or APK" wizard.

            To build a non-distributable snapshot signed with the debug keystore, explicitly opt in:
              ALLOW_DEBUG_RELEASE_SIGNING=true ./gradlew assembleRelease
            or pass -PallowDebugReleaseSigning=true.
            """.trimIndent()
    }

android {
    namespace = "dev.hossain.remotenotify"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "dev.hossain.remotenotify"
        minSdk = 30
        targetSdk = 37
        versionCode = 33
        // 📣 Don't forget to update release notes! 🤓
        versionName = "1.28"

        // Read key or other properties from local.properties
        val localProperties =
            project.rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use {
                Properties().apply { load(it) }
            }
        val apiKey = System.getenv("EMAIL_API_KEY") ?: localProperties?.getProperty("EMAIL_API_KEY") ?: ""
        if (apiKey.isBlank()) {
            error("""
                EMAIL_API_KEY is not set in `local.properties`
                Please add 'EMAIL_API_KEY=your_api_key' to `local.properties` file.
            """.trimIndent())
        }
        buildConfigField("String", "EMAIL_API_KEY", "\"$apiKey\"")

        // Git commit hash to identify build source
        buildConfigField("String", "GIT_COMMIT_HASH", "\"${getGitCommitHash()}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // See `keystore/README.md` for more information
    signingConfigs {
        getByName("debug") {
            storeFile = file("../keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            if (releaseSigningError == null) {
                when {
                    injectedStoreFile != null -> {
                        // Android Studio's Generate Signed App Bundle / APK wizard injects signing
                        // via -Pandroid.injected.signing.*; AGP applies those properties directly.
                    }

                    envReleaseKeystoreFile != null -> {
                        // Real release signing via environment variables (local release or CI).
                        val keystorePassword = checkNotNull(envKeystorePassword)
                        storeFile = rootProject.file(envReleaseKeystoreFile)
                        storePassword = keystorePassword
                        keyAlias = checkNotNull(envKeyAlias)
                        // Use KEY_PASSWORD if set, otherwise fall back to KEYSTORE_PASSWORD
                        keyPassword = envKeyPassword ?: keystorePassword
                    }

                    else -> {
                        // Explicit opt-in for non-distributable local/CI snapshot builds only.
                        logger.warn(
                            "WARNING: Release build is signed with the DEBUG keystore because debug release " +
                                "signing was explicitly enabled. Do not distribute this artifact.",
                        )
                        storeFile = file("../keystore/debug.keystore")
                        storePassword = "android"
                        keyAlias = "androiddebugkey"
                        keyPassword = "android"
                    }
                }
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("release")

            // https://firebase.google.com/docs/crashlytics/get-deobfuscated-reports?platform=android
            // https://developer.android.com/studio/debug/stacktraces
            // https://developer.android.com/tools/retrace
            // https://www.guardsquare.com/manual/tools/retrace
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    room {
        // https://developer.android.com/jetpack/androidx/releases/room#gradle-plugin
        schemaDirectory("$projectDir/schemas")
    }

    lint {
        baseline = file("lint-baseline.xml")
    }

    // Needed for Kover
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

kotlin {
    // See https://kotlinlang.org/docs/gradle-compiler-options.html
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

// Fail only when a release build actually needs the signing config, so debug builds, tests, and
// lint continue to work without any release signing environment variables.
releaseSigningError?.let { errorMessage ->
    tasks.matching { it.name == "validateSigningRelease" }.configureEach {
        val failureMessage = errorMessage
        outputs.upToDateWhen { false }
        doFirst {
            throw GradleException(failureMessage)
        }
    }
}

// Robolectric resolves its android-all runtime jars at test time, outside Gradle's
// dependency resolution. Point it at the same Maven Central mirror to avoid CI 429s.
tasks.withType<Test>().configureEach {
    systemProperty(
        "robolectric.dependency.repo.url",
        "https://maven-central.storage-download.googleapis.com/maven2",
    )
}

// Kotlin Code Coverage - https://github.com/Kotlin/kotlinx-kover
kover {
    // Configure reports for the debug build variant
    // For now use default values, key tasks are
    // - koverHtmlReportDebug - Task to generate HTML coverage report for 'debug' Android build variant
    // - koverXmlReportDebug - Task to generate XML coverage report for 'debug' Android build variant
    reports {
        // filters for all report types of all build variants
        filters {
            excludes {
                androidGeneratedClasses()
                // Exclude generated code and UI boilerplate to focus coverage on business logic
                classes(
                    // Room Database & DAO generated implementations
                    "*_Impl*",
                    "*_Impl$*",
                    "*Dao_Impl*",
                    "*Database_Impl*",
                    // Metro / DI generated factories and binders
                    "*$$$*",
                    "*_Factory*",
                    "*Factory$*",
                    // Compose UI Composables, screens, themes, and views
                    "*.ui.theme.*",
                    "*ScreenKt*",
                    "*ViewKt*",
                    "*ContentKt*",
                    "*ComponentsKt*",
                    "*BottomSheetKt*",
                    "*PreviewKt*",
                    "*ComposableSingletons*",
                    // Android UI entry points
                    "*Activity*",
                    "*Application*",
                )
                annotatedBy(
                    "androidx.compose.runtime.Composable",
                    "androidx.compose.ui.tooling.preview.Preview",
                    "*Composable",
                    "*Parcelize",
                    "*Preview",
                    "javax.annotation.processing.Generated",
                )
            }
        }

        variant("release") {
            // verification only for 'release' build variant
            verify {
                rule {
                    minBound(50)
                }
            }
        }
    }
}


dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.highlight)
    implementation(libs.androidx.adaptive.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.core)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.text.google.fonts)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.properties)

    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.room.ktx)

    implementation(libs.circuit.codegen.annotations)
    implementation(libs.circuit.foundation)
    implementation(libs.circuit.overlay)
    implementation(libs.circuitx.android)
    implementation(libs.circuitx.effects)
    implementation(libs.circuitx.gestureNav)
    implementation(libs.circuitx.overlays)
    implementation(libs.androidx.junit.ktx)
    ksp(libs.circuit.codegen)

    implementation(libs.timber)

    // Retrofit
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.retrofit.converter.moshi)

    // WorkManager
    implementation(libs.androidx.work.runtime.ktx)

    // OkHttp
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)

    // Moshi
    implementation(libs.moshi.kotlin)
    ksp(libs.moshi.kotlin.codegen)

    // Navigation Compose
    implementation(libs.androidx.navigation.compose)

    implementation(libs.eithernet)
    implementation(libs.eithernet.integration.retrofit)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)

    // Google Play In-App Reviews
    implementation(libs.google.play.review)
    implementation(libs.google.play.review.ktx)

    // - - - - - - - - - - - - - - - - - - - - - - - - - - - -
    // Linting
    // - - - - - - - - - - - - - - - - - - - - - - - - - - - -
    lintChecks(libs.compose.lint.checks)

    // - - - - - - - - - - - - - - - - - - - - - - - - - - - -
    // Testing
    // - - - - - - - - - - - - - - - - - - - - - - - - - - - -
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.ui.test.manifest)
    debugImplementation(libs.androidx.ui.tooling)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.google.truth)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.okhttp.mock.webserver)
    testImplementation(libs.retrofit.mock.server)
    testImplementation(libs.robolectric)
}

ksp {
    // Circuit-KSP for Metro
    // https://slackhq.github.io/circuit/code-gen/
    arg("circuit.codegen.mode", "metro")
}

metro {
    // Report destination for Metro debugging and analysis
    // https://zacsweers.github.io/metro/0.13.2/debugging/?h=reportsdestination#reports
    reportsDestination.set(layout.buildDirectory.dir("metro/reports"))
}


// Helper function to get the current Git commit hash (configuration cache compatible)
fun getGitCommitHash(): String {
    return providers.exec {
        commandLine("git", "rev-parse", "--short", "HEAD")
    }.standardOutput.asText.get().trim()
}
