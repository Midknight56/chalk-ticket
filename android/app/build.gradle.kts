import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

apply(from = "../kit/release-check.gradle.kts")

// The Firebase config file is never committed. It is copied in from the private configs folder when present.
val firebaseConfig = file("google-services.json")
val privateConfig = File(
    (findProperty("chalkticket.configs") as String?) ?: "${rootDir}/../../hybrid-kit/configs/chalk-ticket",
    "google-services.json",
)
// Copied on every build when it differs, so a stale copy (one without the Google sign in client) never ships.
if (privateConfig.exists() && (!firebaseConfig.exists() || !firebaseConfig.readBytes().contentEquals(privateConfig.readBytes()))) {
    privateConfig.copyTo(firebaseConfig, overwrite = true)
}
if (firebaseConfig.exists()) apply(plugin = "com.google.gms.google-services")

// shared/ (rules, schemas, prompts, strings, fonts, fixtures) is the one source for all three platforms.
val sharedDir = file("${rootDir}/../shared")
val sharedAssets = layout.buildDirectory.dir("generated/sharedAssets")
val syncShared by tasks.registering(Sync::class) {
    from(sharedDir) {
        exclude("fixtures/**", "logic/**")
    }
    into(sharedAssets.map { it.dir("shared") })
}

android {
    namespace = "com.midknightltd.chalkticket"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.midknightltd.chalkticket"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The release key lives outside git; the Gradle property chalkticket.signing names its note file (set it in the
    // Gradle user properties or with -P). With no note file, a release build is made unsigned, so a fresh clone builds.
    val signingNote = (findProperty("chalkticket.signing") as String?)?.let { file(it) }
    val signingValues = if (signingNote?.exists() == true) signingNote.readLines().filter { "=" in it && !it.startsWith("#") }
        .associate { it.substringBefore("=").trim() to it.substringAfter("=").trim() } else emptyMap()
    if (signingValues.isNotEmpty()) {
        signingConfigs {
            create("release") {
                storeFile = file(signingValues.getValue("KEYSTORE_PATH"))
                storePassword = signingValues.getValue("KEYSTORE_PASSWORD")
                keyAlias = signingValues.getValue("KEY_ALIAS")
                keyPassword = signingValues.getValue("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (signingValues.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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

    sourceSets {
        getByName("main").assets.srcDir(sharedAssets.get().asFile)
        // The emulator batch proof (androidTestDebug GoldenProofFakeTest) reads the golden notes and model answers.
        getByName("androidTestDebug").assets.srcDir("${rootDir}/../shared/fixtures")
        // E-A1 and E-A2: one set of journeys (src/pathTest) for Robolectric on the PC and for the emulator.
        getByName("test").kotlin.srcDir("src/pathTest/java")
        getByName("androidTest").kotlin.srcDir("src/pathTest/java")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.inputs.file(sharedDir.resolve("fixtures/phone-replay-bank.json"))
            it.systemProperty("kit.fixtures", "${rootDir}/../shared/fixtures")
            it.systemProperty("shared.dir", "${rootDir}/../shared")
            it.systemProperty("captures.dir", "${rootDir}/build/captures")
            it.maxHeapSize = "3g"
        }
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*")
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        optIn.add("com.google.firebase.ai.type.PublicPreviewAPI")
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

tasks.named("preBuild") { dependsOn(syncShared) }

// The app's version stays under 1.0 until he approves 1.0 (docs/VERSION-1.0-APPROVED.md must hold his words).
val versionGate by tasks.registering {
    doLast {
        val name = android.defaultConfig.versionName ?: "0"
        val major = name.substringBefore('.').toIntOrNull() ?: 0
        if (major >= 1 && !file("${rootDir}/../docs/VERSION-1.0-APPROVED.md").exists()) {
            throw GradleException("version $name is 1.0 or more without docs/VERSION-1.0-APPROVED.md")
        }
    }
}
tasks.named("preBuild") { dependsOn(versionGate) }

// A device test or install with no ANDROID_SERIAL goes to every phone adb sees, a personal phone too, and a device
// test uninstalls the app there after. So these tasks stop before any work unless ANDROID_SERIAL names one device.
gradle.taskGraph.whenReady {
    val toDevice = allTasks.filter { it.project == project && Regex("^(connected\\w*AndroidTest|install\\w+|uninstall\\w+)$").matches(it.name) }
    if (toDevice.isNotEmpty() && System.getenv("ANDROID_SERIAL").isNullOrBlank()) {
        throw GradleException(
            "${toDevice.first().name} needs ANDROID_SERIAL set to one device (for example emulator-5554), " +
                "or it reaches every phone adb sees.",
        )
    }
}

// A device test run that ran no test fails. The test engine starts its own adb with the default server port (5037):
// it does not pass on ANDROID_ADB_SERVER_PORT, so with the device on another adb server it found no device, ran 0
// tests and still ended in BUILD SUCCESSFUL.
/** Reports written since [since] under [dir], and the tests they ran (the tests="N" of each report's first suite tag). */
fun connectedTestCount(dir: File, since: Long): Pair<Int, Int> {
    val reports = dir.walkTopDown()
        .filter { it.isFile && it.name.startsWith("TEST-") && it.name.endsWith(".xml") && it.lastModified() >= since }
        .toList()
    return reports.size to reports.sumOf { Regex("<testsuites?\\b[^>]*\\btests=\"(\\d+)\"").find(it.readText())?.groupValues?.get(1)?.toInt() ?: 0 }
}
val connectedResults = layout.buildDirectory.dir("outputs/androidTest-results/connected").get().asFile
tasks.matching { Regex("^connected\\w*AndroidTest$").matches(it.name) }.configureEach {
    var started = 0L
    doFirst { started = System.currentTimeMillis() }
    doLast {
        val (reports, ran) = connectedTestCount(connectedResults, started - 2000)
        if (ran == 0) {
            val port = System.getenv("ANDROID_ADB_SERVER_PORT")
            throw GradleException(
                "$name ran 0 tests on ${System.getenv("ANDROID_SERIAL")} ($reports reports). The test engine asks the adb " +
                    "server on port 5037" + (if (!port.isNullOrBlank() && port != "5037") ", not ANDROID_ADB_SERVER_PORT=$port" else "") +
                    ": the device must be listed by `adb -P 5037 devices`, or run the test APK with `adb -P ${port ?: "5037"} shell am instrument`.",
            )
        }
    }
}

// A typed answer on the phone: the on device library builds the name of X_MlKitCompanion from the run time name of X.
// So a release build must keep the name of every such X (proguard-rules.pro). Renamed, the read on the phone fails
// before the model is asked, and only in a release build.
val typedAnswerNames by tasks.registering {
    description = "Checks R8 kept the name of every class the on device model answers with."
    val mappingFile = layout.buildDirectory.file("outputs/mapping/release/mapping.txt")
    doLast {
        val mapping = mappingFile.get().asFile
        if (!mapping.exists()) throw GradleException("typedAnswerNames: no $mapping. Run assembleRelease first.")
        val names = Regex("""^(\S+) -> (\S+):""", RegexOption.MULTILINE).findAll(mapping.readText())
            .associate { it.groupValues[1] to it.groupValues[2] }
        val answers = names.keys.filter { it.endsWith("_MlKitCompanion") }.map { it.removeSuffix("_MlKitCompanion") }.sorted()
        if (answers.isEmpty()) throw GradleException("typedAnswerNames: no _MlKitCompanion class in $mapping")
        val renamed = answers.filter { names[it] != it }
        if (renamed.isNotEmpty()) {
            throw GradleException("typedAnswerNames FAIL: R8 renamed " + renamed.joinToString { "$it -> ${names[it]}" })
        }
        println("typedAnswerNames PASS: ${answers.size} answer classes keep their names")
    }
}
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(typedAnswerNames) }

// ML Kit genai-prompt 1.0.0-beta5 loads com.google.gson.internal.bind.JavaTimeTypeAdapters by name from its own copy
// of Gson. Gson 2.14.0 has such a class. R8 opens its constructor, so the load works and the cast then throws
// ClassCastException: every typed read on the phone fails, in release builds only. Gson 2.13.2 has no such class, so
// the load fails safely (the constraint under dependencies). This task checks the release build holds no such class.
val onPhoneModelGson by tasks.registering {
    description = "Checks the release build holds no Gson class the on device model library would load by name."
    val mappingFile = layout.buildDirectory.file("outputs/mapping/release/mapping.txt")
    doLast {
        val mapping = mappingFile.get().asFile
        if (!mapping.exists()) throw GradleException("onPhoneModelGson: no $mapping. Run assembleRelease first.")
        val clash = "com.google.gson.internal.bind.JavaTimeTypeAdapters -> "
        if (mapping.useLines { lines -> lines.any { it.startsWith(clash) } }) {
            throw GradleException("onPhoneModelGson FAIL: the release holds JavaTimeTypeAdapters. Hold Gson at 2.13.2.")
        }
        println("onPhoneModelGson PASS: no JavaTimeTypeAdapters in the release")
    }
}
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(onPhoneModelGson) }

dependencies {
    implementation(project(":kit"))
    ksp("com.google.firebase:firebase-ai-ksp-processor:17.0.0")

    // See onPhoneModelGson above. gRPC (Firestore) asks for 2.14.0 and uses only Gson's JSON reader.
    constraints {
        implementation("com.google.code.gson:gson") {
            version { strictly("2.13.2") }
            because("2.14.0 breaks typed reads on the phone model in release builds")
        }
    }

    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.4.21")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.ext:junit:1.3.0")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.4.21")
}

// Batch proof build (-Pproof only): kit proof.gradle.
apply(from = "../kit/proof.gradle")
