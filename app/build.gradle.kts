import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.chaquopy)
}

// Release signing is read from an optional, gitignored keystore.properties.
// Without it, assembleRelease produces an unsigned APK for local inspection;
// APKs published on GitHub Releases must be signed with the release keystore.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) keystorePropertiesFile.inputStream().use { load(it) }
}
val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !keystoreProperties.getProperty(it).isNullOrBlank() }

// Google Drive OAuth Desktop client credentials come from an optional, gitignored
// drive-credentials.properties at the repository root. Without it Drive sync is disabled.
val driveCredentialsFile = rootProject.file("drive-credentials.properties")
val driveCredentials = Properties().apply {
    if (driveCredentialsFile.exists()) driveCredentialsFile.inputStream().use { load(it) }
}
fun driveCredential(key: String): String = driveCredentials.getProperty(key, "").trim()
fun buildConfigString(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

android {
    useLibrary("android.test.runner", false)
    useLibrary("android.test.base", false)
    namespace = "com.xnotes"
    compileSdk = 36
    // Pinned toolchain for the vendored native builds.
    ndkVersion = "27.0.12077973"

    // Optional local Lean 4 Android runtime built by the polars-lean4-android submodule.
    // Its dist/ directory is added as a native-library/assets source when built; the Gradle
    // build without artifacts still succeeds (Companion Lean mode keeps working).
    val leanDist = rootProject.file("polars-lean4-android/dist")
    sourceSets.getByName("main") {
        val leanJniAbi = File(leanDist, "arm64-v8a")
        if (leanJniAbi.isDirectory) jniLibs.srcDir(leanDist)
        val leanAssets = File(leanDist, "assets")
        if (leanAssets.isDirectory) assets.srcDir(leanAssets)
    }

    defaultConfig {
        applicationId = "com.notes"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "android.test.InstrumentationTestRunner"
        versionCode = 109
        versionName = "1.0.04"
        buildConfigField("String", "DRIVE_CLIENT_ID", buildConfigString(driveCredential("drive.client.id")))
        buildConfigField("String", "DRIVE_CLIENT_SECRET", buildConfigString(driveCredential("drive.client.secret")))
        buildConfigField("String", "CALENDAR_CLIENT_ID", buildConfigString(driveCredential("calendar.client.id").ifBlank { driveCredential("drive.client.id") }))
        buildConfigField("String", "CALENDAR_CLIENT_SECRET", buildConfigString(driveCredential("calendar.client.secret").ifBlank { driveCredential("drive.client.secret") }))
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_static"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    packaging {
        jniLibs {
            // The tree-sitter parser tables gzip ~6x: compressed packaging keeps the
            // APK at ~12MB instead of ~30MB, at the cost of extract-on-install.
            useLegacyPackaging = true
            // ONNX Runtime ships inside the APK: the handwritten-maths model files are the
            // only on-demand download (see MathOcr), so inference works offline after that.
            // The vendored Onyx pen SDK AARs each embed libc++_shared.so: keep one copy.
            pickFirsts += listOf("**/libc++_shared.so")
        }
    }

    // Omit AGP dependency metadata from the APK signing block.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
            // R8 shrinks/optimises release builds (see proguard-rules.pro for the few keeps). R8
            // output is reproducible (pinned AGP fixes the R8 version + mapping); the one
            // non-reproducible artefact, the baseline profile, is dropped below (see ArtProfile).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    // Lists every values-* translation in the manifest so Android 13+ offers a per-app language.
    androidResources {
        generateLocaleConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// On-demand scientific Python runtime. Only arm64-v8a is built (defaultConfig abiFilters),
// matching the app's single supported ABI; all packages are pinned and cached for offline
// Gradle builds after the first dependency resolution.
// A reproducible Python 3.10 host interpreter for Chaquopy's pip/proxy steps. It is vendored
// as a small compressed standalone CPython under tools/ and extracted into the ignored build
// directory on demand, so no external /tmp or system Python installation is required.
val python310Archive = rootProject.file("tools/python310-linux-x86_64.tar.gz")
val python310Dir = rootProject.layout.buildDirectory.dir("python310").get().asFile
val python310Exe = File(python310Dir, "bin/python3.10")
fun ensurePython310(): File {
    val ready = File(python310Dir, ".ready")
    if (!ready.isFile && python310Archive.isFile) {
        python310Dir.deleteRecursively()
        python310Dir.mkdirs()
        rootProject.copy {
            from(rootProject.tarTree(rootProject.resources.gzip(python310Archive)))
            into(python310Dir)
        }
        python310Exe.setExecutable(true, false)
        python310Dir.walkTopDown().filter { it.isFile && it.path.contains("lib-dynload") }.forEach { it.setExecutable(true, false) }
        ready.writeText("ok")
    }
    return python310Exe
}

chaquopy {
    defaultConfig {
        version = "3.10"
        val buildPy = providers.environmentVariable("CHAQUOPY_BUILD_PYTHON")
            .orElse(ensurePython310().absolutePath)
            .get()
        buildPython(buildPy)
        pip {
            install("numpy==1.23.3")
            install("scipy==1.8.1")
            install("sympy==1.12.1")
            install("matplotlib==3.6.0")
            install("pillow==11.0.0")
        }
        extractPackages("matplotlib")
    }
}

// AGP's auto-merged baseline profile (assets/dexopt/baseline.prof, built from the
// Compose/AndroidX library profiles) is not reproducible across build hosts, so omit
// it from release builds. Tradeoff: slightly slower first-run startup (no ART pre-warm profile).
tasks.configureEach {
    if (name.contains("ArtProfile")) enabled = false
}

dependencies {
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    // Kuiver's own JetBrains-compose transitives are excluded: the project already
    // provides the same classes via androidx (BOM-pinned), and the republished
    // 1.12.0 artifacts would demand AGP 9.1+ and duplicate every compose class.
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.pdfbox.android)
    implementation(libs.androidsvg)
    implementation(libs.mlkit.digital.ink)
    implementation(libs.commonmark)
    implementation(libs.commonmark.gfm.tables)
    implementation(libs.commonmark.gfm.strikethrough)
    implementation(libs.commonmark.task.list.items)
    implementation(libs.commonmark.autolink)
    implementation(libs.latex.base)
    implementation(libs.latex.parser)
    implementation(libs.latex.renderer)
    implementation(libs.commonmark.footnotes)
    implementation(libs.commonmark.frontmatter)
    implementation(libs.commonmark.alerts)
    implementation(libs.onnxruntime.android)
    implementation(libs.androidx.work.runtime)
    // Onyx BOOX low-latency stylus (vendored AARs in app/libs: repo.boox.com needs a
    // weakened TLS setup most builders don't have, so the SDK ships with the source).
    // Transitive deps are skipped (the POMs reference unresolvable artifacts); RxJava 2
    // is the only internal dependency used on the pen path, added back explicitly.
    // Hidden-API bypass must init in XnotesApp.attachBaseContext before any SDK class loads.
    implementation(files("libs/onyxsdk-pen-1.4.12.aar"))
    implementation(files("libs/onyxsdk-base-1.7.7.aar"))
    implementation(files("libs/onyxsdk-device-1.2.31.aar"))
    implementation(libs.hiddenapibypass)
    implementation(libs.rxjava)
    implementation(libs.rxandroid)
    // Standard-device low-latency ink (S Pen and other digitizers): Jetpack
    // front-buffered rendering + motion prediction. See JetpackWetPad/StylusPredictor.
    implementation(libs.graphics.core)
    implementation(libs.input.motionprediction)
    debugImplementation(libs.androidx.ui.tooling)
    // Bouncy Castle ships two artifact lines: jdk15to18 (Java 8+) and jdk18on (Java 8+,
    // multi-release). PDFBox pulls the former transitively while OpenPGP needs the latter.
    // Both contain the same classes, so keep exactly one line: the OpenPGP artifacts and
    // bcpkix (PDFBox's signature support) all resolve to jdk18on.
    implementation(libs.bouncycastle.prov)
    implementation(libs.bouncycastle.bcpg)
    implementation(libs.bouncycastle.bcpkix)
    configurations.configureEach {
        exclude(group = "org.bouncycastle", module = "bcprov-jdk15to18")
        exclude(group = "org.bouncycastle", module = "bcutil-jdk15to18")
        exclude(group = "org.bouncycastle", module = "bcpkix-jdk15to18")
    }

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kxml2)
    androidTestImplementation(libs.junit)
}
