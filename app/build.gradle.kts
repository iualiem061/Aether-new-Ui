import java.util.Base64
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    // Kotlin support is built into AGP 9: no org.jetbrains.kotlin.android plugin.
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("io.github.takahirom.roborazzi")
}

// Release signing for CI. When the four KEYSTORE_* environment variables are set
// (GitHub Actions repository secrets or a local export), assembleRelease signs
// the APK with the decoded keystore. Without them the release APK is built
// UNSIGNED — fine for local testing only, never distribute unsigned builds.
val ciKeystoreB64: String? = providers.environmentVariable("KEYSTORE_BASE64").orNull
val ciStorePass: String? = providers.environmentVariable("KEYSTORE_PASSWORD").orNull
val ciKeyAlias: String? = providers.environmentVariable("KEY_ALIAS").orNull
val ciKeyPass: String? = providers.environmentVariable("KEY_PASSWORD").orNull
val ciSigningReady =
    ciKeystoreB64 != null && ciStorePass != null && ciKeyAlias != null && ciKeyPass != null

android {
    namespace = "com.aethergui.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.aethergui.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 57
        versionName = "1.2.20"

        // Bundled aether core version (kept in app/src/main/jniLibs/<abi>/libaether.so).
        // Update this together with the binary when upgrading the core.
        buildConfigField("String", "AETHER_CORE_VERSION", "\"v2.5.0\"")
        buildConfigField("String", "AETHER_RELEASES_URL", "\"https://github.com/CluvexStudio/Aether/releases\"")
        buildConfigField("String", "AETHER_REPO_URL", "\"https://github.com/CluvexStudio/Aether\"")
        // The Xray engine rides libxray.so. v26.6.27 is bundled on purpose:
        // it is the last Xray release that still dials plain (no-TLS)
        // VLESS/Trojan public configs, which most free lists consist of;
        // v26.7.11+ forbids them with no opt-out. Official Android builds
        // cover arm64 + x86_64; armeabi-v7a carries the upstream linux
        // arm32-v7a build of the same release.
        buildConfigField("String", "XRAY_CORE_VERSION", "\"v26.6.27\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Signed release builds when keystore secrets are present in the environment.
    signingConfigs {
        if (ciSigningReady) {
            create("releaseEnv") {
                val ksDir = File(rootProject.layout.buildDirectory.get().asFile, "ci-signing")
                ksDir.mkdirs()
                val ksFile = File(ksDir, "release.keystore")
                ksFile.writeBytes(Base64.getDecoder().decode(ciKeystoreB64))
                storeFile = ksFile
                storeType = "PKCS12"
                storePassword = ciStorePass
                keyAlias = ciKeyAlias
                keyPassword = ciKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (ciSigningReady) {
                signingConfig = signingConfigs.getByName("releaseEnv")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        // CI emulator smoke run: AGP managed device (downloads the system
        // image, boots headless). Wired into the screenshot workflow only
        // while the ci-emulator-smoke.txt marker exists, so ordinary
        // screenshot pushes stay fast.
        managedDevices {
            localDevices {
                create("pixel6Api35") {
                    device = "Pixel 6"
                    apiLevel = 35
                    systemImageSource = "google"
                }
            }
        }
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.testLogging {
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                    showCauses = true
                    showStackTraces = true
                }
            }
        }
    }

    // v1.1.1, the user's ask: "several builds for every processor type of
    // phone". The one-size APK (~118 MB) becomes FOUR: a slim arm64-v8a (the
    // flagship-and-everything-modern pick), armeabi-v7a (older 32-bit phones),
    // x86_64 (emulators / rare Intel phones) and the universal fallback that
    // carries all ABIs like the old single APK did. Every split keeps the SAME
    // versionCode so a sideload upgrade can move between them freely (same
    // signature, same version) - pick the smallest one that fits the phone.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The aether core and tun2socks engine are shipped as native libraries.
    // useLegacyPackaging = true is REQUIRED: the core is exec'd via
    // ProcessBuilder, so libaether.so must be extracted to nativeLibraryDir
    // (the only exec-allowed location on API 29+). With false the .so stays
    // inside the APK and the core can never start on any device.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    sourceSets {
        // Compose resources (fonts) live in the standard location.
        getByName("main").assets.srcDirs("src/main/assets")
    }
}

// Kotlin 2.5 removed the old kotlinOptions { jvmTarget } DSL; the compilerOptions
// extension replaces it for Android modules too.
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Compose 1.12.x + Material3 1.5.0: the Expressive wave with public APIs.
    // material3 1.5.0 is built against compose 1.12; compose 1.13 would need
    // compileSdk 37.1 (a minor SDK release), so 1.12.1 is the right pairing.
    implementation("androidx.compose.ui:ui:1.12.1")
    implementation("androidx.compose.ui:ui-graphics:1.12.1")
    implementation("androidx.compose.ui:ui-tooling-preview:1.12.1")
    implementation("androidx.compose.foundation:foundation:1.12.1")
    implementation("androidx.compose.animation:animation:1.12.1")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    debugImplementation("androidx.compose.ui:ui-tooling:1.12.1")

    // Activity / lifecycle / core
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-service:2.11.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    // Internal browser proxy routing: ProxyController routes WebView
    // traffic through the app SOCKS inbound (dashboard loopback bypassed).
    implementation("androidx.webkit:webkit:1.14.0")

    // QR code scanning (CameraX preview + zxing decoding)
    val camerax = "1.6.2"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.zxing:core:3.5.3")

    // Country flags: SVG assets in assets/flags rendered through Coil + its
    // SVG decoder. No emoji flags, per the design rule.
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")

    // tun2socks engine (hev-socks5-tunnel JNI wrapper) for full-device VPN mode
    implementation("com.zaneschepke:hevtunnel:1.0.1")

    // Persistence
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // v1.1.2: the Glance widget pack was REMOVED at the creator's request
    // (the open-crash report) - no more widget dependency, receivers or
    // resources; the APK is smaller and the launcher surface is quiet.
    // v1.1.0 (motion section): baseline-profile installer for faster cold start
    // on every GPU/generation pair.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // v1.0.21: the pure-logic unit tests (subscription parsing, health
    // thresholds, latency ring buffer) - plain JVM, no Robolectric.
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.5.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.84.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.84.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.12.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.12.1")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.12.1")
}

// CI GATE: the screenshot workflow runs :app:recordRoborazziDebug on
// every push to the working branch and the workflow file itself cannot
// be edited from here (token has no workflow scope). While the marker
// file exists (it must - see ci-emulator-smoke.txt), that command runs
// the unit tests AND the managed-device emulator smoke test first, so
// CI gates on unit + emulator + screenshots, never screenshots alone.
if (rootProject.file("ci-emulator-smoke.txt").exists()) {
    // GitHub-hosted runners expose /dev/kvm without usable permissions;
    // the emulator refuses to start ("x86_64 emulation currently requires
    // hardware acceleration") until the udev rule below is applied.
    val enableKvm = tasks.register<Exec>("enableKvmForEmulator") {
        commandLine(
            "bash", "-c",
            "echo 'KERNEL==\"kvm\", GROUP=\"kvm\", MODE=\"0666\", " +
                "OPTIONS+=\"static_node=kvm\"' | " +
                "sudo tee /etc/udev/rules.d/99-kvm4all.rules && " +
                "sudo udevadm control --reload-rules && " +
                "sudo udevadm trigger --name-match=kvm && ls -l /dev/kvm",
        )
    }
    // The managed-device HTML report is not uploaded by the screenshot
    // workflow, so print its failure text into the CI log.
    val printEmulatorReport = tasks.register("printEmulatorReport") {
        doLast {
            val dir = layout.buildDirectory.dir(
                "reports/androidTests/managedDevice/debug/pixel6Api35",
            ).get().asFile
            println("=== emulator test report: $dir ===")
            dir.walkTopDown().filter { it.isFile && it.extension == "html" }
                .forEach { f ->
                    val text = f.readText()
                        .replace(Regex("<[^>]+>"), " ")
                        .replace(Regex("\\s+"), " ")
                    println("--- ${f.name}: ${text.take(4000)}")
                }
            val outputs = layout.buildDirectory.dir(
                "outputs/androidTest-results/managedDevice/debug/pixel6Api35",
            ).get().asFile
            outputs.walkTopDown().filter { it.isFile }.forEach { f ->
                println("--- ${f.name}: ${f.readText().take(60000)}")
            }
        }
    }
    tasks.configureEach {
        if (name == "recordRoborazziDebug") {
            dependsOn("testDebugUnitTest", "pixel6Api35DebugAndroidTest")
        }
        if (name == "pixel6Api35Setup") {
            dependsOn(enableKvm)
        }
        if (name == "pixel6Api35DebugAndroidTest") {
            finalizedBy(printEmulatorReport)
        }
    }
}
