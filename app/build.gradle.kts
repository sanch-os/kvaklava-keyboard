import com.android.build.api.variant.ApplicationVariant
import java.net.URI
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("plugin.serialization") version "2.4.0"
    kotlin("plugin.compose") version "2.4.0"
}

android {
    compileSdk = 37

    // KvaKlava: the subscription. Its server's address is fixed when the app is built and cannot be changed on the
    // phone: -Pkva.gateway=https://… ; without it the build has no subscription at all and asks no server.
    // -Pkva.play=true makes the build for Google Play, where the subscription is used but never sold.
    val kvaGateway = (project.findProperty("kva.gateway") as String?).orEmpty().trim().trimEnd('/')
    require(kvaGateway.isEmpty() || Regex("^https?://[A-Za-z0-9.:/_-]+$").matches(kvaGateway)) {
        "kva.gateway must be an http(s) address, got: $kvaGateway"
    }
    val kvaPlay = (project.findProperty("kva.play") as String?) == "true"

    defaultConfig {
        applicationId = "app.aiklava.keyboard" // AI-Klava
        // KvaKlava: Android 8. Upstream stays on 21 and holds its libraries back for that. The frog's key needs 23
        // and its neural network 24; in October 2026 a floor of 26 left out about 0.6% of phones.
        minSdk = 26
        targetSdk = 37
        versionCode = 4243
        // a build that talks to a gateway on this machine carries it in its name, so it is never taken for a real one
        versionName = "0.4.4" + if (kvaGateway.startsWith("http://")) "-local" else ""
        buildConfigField("String", "KVA_GATEWAY", "\"$kvaGateway\"")
        buildConfigField("boolean", "KVA_PLAY", kvaPlay.toString())
        ndk {
            abiFilters.clear()
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
        }
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }

    // KvaKlava: the release key lives outside the repository; keystore.properties (never committed) says where.
    // Without that file the release build still works, it just comes out unsigned
    val keystoreProperties = Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }
    val hasReleaseKey = keystoreProperties.getProperty("storeFile")?.let { File(it).exists() } == true
    signingConfigs {
        if (hasReleaseKey) create("release") {
            storeFile = File(keystoreProperties.getProperty("storeFile"))
            storePassword = keystoreProperties.getProperty("storePassword")
            keyAlias = keystoreProperties.getProperty("keyAlias")
            keyPassword = keystoreProperties.getProperty("storePassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
        create("nouserlib") { // same as release, but does not allow the user to provide a library
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
        }
        debug {
            // "normal" debug has minify for smaller APK to fit the GitHub 25 MB limit when zipped
            // and for better performance in case users want to install a debug APK
            isMinifyEnabled = true
            isJniDebuggable = false
            applicationIdSuffix = ".debug"
        }
        create("runTests") { // build variant for running tests on CI that skips tests known to fail
            isMinifyEnabled = false
            isJniDebuggable = false
        }
        create("debugNoMinify") { // for faster builds in IDE
            isDebuggable = true
            isMinifyEnabled = false
            isJniDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
            isDefault = true
        }
        create("widgets") { // the widgets branch as its own app, beside the user's own debug keyboard, until widgets move into the main version
            initWith(getByName("debugNoMinify"))
            applicationIdSuffix = ".widgets"
            isDefault = false
        }

        androidComponents.onVariants { variant: ApplicationVariant ->
            if (variant.buildType == "debug") {
                // got a little too big for GitHub after some dependency upgrades, so we remove the largest dictionary
                variant.androidResources.ignoreAssetsPatterns = listOf("main_ro.dict")
                variant.proguardFiles = emptyList()
                //noinspection ProguardAndroidTxtUsage we intentionally use the "normal" file here
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/dontoptimize.pro"))
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/proguard-rules.pro"))
            }
            variant.outputs.forEach { output ->
                if (output is com.android.build.api.variant.impl.VariantOutputImpl) {
                    output.outputFileName = "KvaKlava_${defaultConfig.versionName}-${variant.buildType}.apk"
                }
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }

    externalNativeBuild {
        ndkBuild {
            path = File("src/main/jni/Android.mk")
        }
    }
    ndkVersion = "28.0.13004108"

    packaging {
        jniLibs {
            // shrinks APK by 3 MB, zipped size unchanged
            useLegacyPackaging = true
            // AI-Klava: the speech engine is about 10 MB per processor type, so it ships for 64-bit ARM only
            // (practically every phone since 2017); elsewhere the "on the phone" choice says it is unavailable
            excludes += listOf(
                "lib/armeabi-v7a/libsherpa-onnx-jni.so", "lib/x86/libsherpa-onnx-jni.so",
                "lib/x86/libonnxruntime.so", "lib/x86_64/libsherpa-onnx-jni.so",
                // AI-Klava: the language model engine, for 64-bit ARM only as well
                "lib/armeabi-v7a/libllm_inference_engine_jni.so", "lib/x86/libllm_inference_engine_jni.so",
                "lib/x86_64/libllm_inference_engine_jni.so",
            )
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // see https://github.com/HeliBorg/HeliBoard/issues/477
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // AI-Klava: from a bundle Google Play installs only the languages the phone's system is set to. A keyboard
    // shows its texts in the language of every layout the user adds, so all languages have to be on the phone
    bundle {
        language {
            enableSplit = false
        }
    }

    namespace = "helium314.keyboard.latin"
    lint {
        abortOnError = true
        // AI-Klava: a call that needs a newer Android than minSdk closes the keyboard on older phones. A release
        // build looks only at "fatal" findings, so this kind is made one: such a build stops instead of shipping
        fatal += "NewApi"
    }
}

// AI-Klava: the on-device speech engine (sherpa-onnx, Apache-2.0). It is not in Maven Central, so the file of the
// official GitHub release is fetched once and must match the checksum published with that release.
// A file that differs is deleted and stops the build: nothing unverified gets into the app.
val sherpaOnnxAar = layout.projectDirectory.file("libs/sherpa-onnx-static-link-onnxruntime-2.0.4.aar").asFile
val fetchSherpaOnnx = tasks.register("fetchSherpaOnnx") {
    val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar"
    val sha256 = "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087"
    val target = sherpaOnnxAar
    doLast {
        if (!target.exists()) {
            target.parentFile.mkdirs()
            val part = File(target.path + ".part")
            URI(url).toURL().openStream().use { input -> part.outputStream().use { output -> input.copyTo(output) } }
            part.renameTo(target)
        }
        val digest = MessageDigest.getInstance("SHA-256")
        target.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        if (actual != sha256) {
            target.delete()
            throw GradleException("sherpa-onnx: checksum mismatch, expected $sha256 but the file has $actual")
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(fetchSherpaOnnx) }

dependencies {
    implementation(files(sherpaOnnxAar)) // AI-Klava: speech recognition on the phone
    implementation("org.apache.commons:commons-compress:1.28.0") // AI-Klava: unpacks the downloaded speech model (tar.bz2)
    implementation("com.google.mediapipe:tasks-genai:0.10.35") // AI-Klava: runs a language model on the phone (Apache-2.0)
    // androidx
    implementation("androidx.core:core-ktx:1.17.0") // 1.18.0 requires minSdk 23
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.autofill:autofill:1.3.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")

    // kotlin
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    // KvaKlava widgets: reading a QR code from a picture the person picks (Apache 2.0, no Google services)
    implementation("com.google.zxing:core:3.5.3")

    // compose
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(platform("androidx.compose:compose-bom:2025.11.01")) // newer requires minSdk 23
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    "debugNoMinifyImplementation"("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("sh.calvin.reorderable:reorderable:3.1.0") // for easier re-ordering
    implementation("com.github.skydoves:colorpicker-compose:1.1.3") // for user-defined colors, newer requires minSdk 23

    // test
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit")
    testImplementation("org.mockito:mockito-core:5.23.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:runner:1.7.0")
    testImplementation("androidx.test:core:1.7.0")
}
