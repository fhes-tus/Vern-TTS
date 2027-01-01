import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystorePropertiesFile = rootProject.file("local.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

val abiSplit = providers.gradleProperty("vern.abiSplit").map { it.toBoolean() }.getOrElse(false)

android {
    signingConfigs {
        create("release") {
            // Credentials live ONLY in untracked local.properties — never hardcode
            // fallbacks here; this file is public on GitHub. Empty string (not error())
            // keeps debug builds working on machines without release credentials.
            storeFile = file("../keystore/veritas-reader-test-release.jks")
            storePassword = keystoreProperties.getProperty("RELEASE_STORE_PASSWORD") ?: ""
            keyAlias = "veritasreader"
            keyPassword = keystoreProperties.getProperty("RELEASE_KEY_PASSWORD") ?: ""
        }
    }

    buildTypes {
        debug {
            isPseudoLocalesEnabled = true
            // Instrumentation can use a separate package without uninstalling the
            // preview library that the user is currently testing.
            applicationIdSuffix = providers.gradleProperty("debugApplicationIdSuffix").getOrElse(".preview")
            signingConfig = signingConfigs.getByName("release")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Omit upload-only native symbols from the AAB; runtime libraries and R8 mapping remain.
            ndk.debugSymbolLevel = "NONE"
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    namespace = "com.veritas.reader"
    dynamicFeatures += setOf(":menu_translation")
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.veritas.reader"
        minSdk = 28
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 58
        versionName = "3.2.0"

        // With -Pvern.abiSplit=true the APK build makes one file per phone type instead (see splits).
        if (!abiSplit) ndk {
            abiFilters.addAll(setOf("armeabi-v7a", "arm64-v8a"))
        }
    }

    // One APK per phone type for copies shared outside Play (Telegram, GitHub): the voice engine's native
    // libraries are about 23 MB per type, so each file is about 19 MB smaller than one holding both.
    // Play builds the same split from the App Bundle by itself. Usage: assembleRelease -Pvern.abiSplit=true
    splits {
        abi {
            isEnable = abiSplit
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }


    buildFeatures {
        compose = true
        resValues = true
        buildConfig = true
    }

    // Every built-in interface language is available before an optional download.
    bundle { language { enableSplit = false } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        jniLibs {
            // Android uses the self-contained JNI entry point, which links only ONNX Runtime
            // and system libraries. The separate C/C++ entry points are not used by the app.
            excludes += setOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
        }
        resources {
            // PDFBox pulls Bouncy Castle in for PDF certificate and encryption handling.
            // That drags along the post-quantum Picnic parameter tables — lowmcL5 alone is
            // 749 KB of .properties data — which nothing on the PDF path ever reads. R8
            // cannot strip them because they are jar resources, not classes.
            excludes += setOf("org/bouncycastle/pqc/**")
        }
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
}

dependencies {
    // 2.0.2 asks for compileSdk 37.2; this app compiles against 37.1 (24 December 2026).
    implementation("io.github.kyant0:backdrop-android:2.0.1") {
        exclude(group = "org.jetbrains.compose.ui")
        exclude(group = "org.jetbrains.compose.foundation")
    }
    implementation("io.github.kyant0:shapes-android:1.2.1") {
        exclude(group = "org.jetbrains.compose.ui")
        exclude(group = "org.jetbrains.compose.foundation")
    }
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.window:window:1.5.1")
    // One shared network client for every request Vern makes, with IPv4-first lookups, a secure-DNS
    // fallback and connection racing for mobile networks whose IPv6 fails (16 December 2026).
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:5.5.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // Used extended icons are copied unchanged under src/main/java/androidx/compose/material/icons.
    // Core retains Icons, ImageVector helpers and the standard small icon set.
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.palette:palette-ktx:1.1.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.media3:media3-session:1.11.2")
    implementation("androidx.pdf:pdf-viewer-fragment:1.0.0-beta01")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    implementation("com.google.android.gms:play-services-mlkit-language-id:17.0.0")
    // Reads the pairing code of Vern on a PC with Google's own camera screen, so Vern asks for no camera permission.
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.android.play:feature-delivery:2.1.0")
    implementation("com.google.android.play:app-update:2.1.0")
    // Shared classes are supplied by base even after a feature is installed.
    // Match translate:17.0.3's runtime so its registrar can resolve CloseGuard.Factory.
    implementation("com.google.mlkit:common:18.11.1")
    implementation("com.google.mlkit:playstore-dynamic-feature-support:16.0.0-beta2") {
        // The support bridge predates the separate delivery libraries. Use the
        // maintained feature-delivery API instead of its old monolithic Play Core.
        exclude(group = "com.google.android.play", module = "core")
    }
    // 2.10+ stops foreground work when Android 15+ ends a dataSync service at its time limit; 2.9 let the app crash
    // (ForegroundServiceDidNotStopInTimeException on the owner's phone, 21 December 2026).
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("com.google.re2j:re2j:1.9")
    implementation("org.jsoup:jsoup:1.24.1")
    constraints {
        implementation("org.apache.commons:commons-lang3:3.22.0") {
            because("Fix CVE-2025-48924 in the Commons Compress dependency graph.")
        }
        implementation("org.bouncycastle:bcpkix-jdk15to18:1.87") {
            because("Keep PDFBox Android's certificate/parser dependency line current for lint and security review.")
        }
        implementation("org.bouncycastle:bcprov-jdk15to18:1.87") {
            because("Keep PDFBox Android's crypto provider dependency line current for lint and security review.")
        }
        implementation("org.bouncycastle:bcutil-jdk15to18:1.87") {
            because("Keep PDFBox Android's Bouncy Castle utility dependency line current for lint and security review.")
        }
    }
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.6.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.6.0")
}
