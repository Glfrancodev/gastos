import io.github.glfrancodev.gastos.buildlogic.AppVersion

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/**
 * Versión de la app.
 * - En el workflow de release viene del tag (variable `GASTOS_VERSION`, por ejemplo `1.2.3`).
 * - En builds locales y del CI es `0.0.0-dev`.
 * El cálculo de `versionCode` vive en `buildSrc` (`AppVersion`), con sus tests.
 */
val appVersionName: String =
    providers.environmentVariable("GASTOS_VERSION").orElse(AppVersion.DEV_VERSION_NAME).get()
val appVersionCode: Int = AppVersion.versionCode(appVersionName)

android {
    namespace = "io.github.glfrancodev.gastos"
    compileSdk = libs.versions.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.compileSdkMinor.get().toInt()

    defaultConfig {
        applicationId = "io.github.glfrancodev.gastos"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionName = appVersionName
        versionCode = appVersionCode
        // Solo ABIs ARM de celulares reales (64 y 32 bits): evita ~23 MB de bibliotecas x86/x86_64
        // de ML Kit pensadas solo para emuladores.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        // Keystore de debug compartida a propósito (no es secreta): así los APK de debug del CI
        // se instalan uno encima del otro sin perder datos ni permisos.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // La firma de release sale de variables de entorno (en CI, de los secrets GASTOS_*).
        val keystorePath = providers.environmentVariable("GASTOS_KEYSTORE_PATH").orNull
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = providers.environmentVariable("GASTOS_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("GASTOS_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("GASTOS_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sin los secrets (PRs y builds locales) se firma con la keystore de debug: así el CI
            // compila el release con R8 en cada PR. El workflow de release exige los secrets.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        // En AGP 9 + Robolectric, `testDebugUnitTest` lee los assets desde `mergeDebugAssets` (no
        // desde `test`). Se expone `app/schemas/` solo en `debug` para que `MigrationTestHelper`
        // valide todas las versiones sin empaquetar esquemas en el APK de `release`.
        getByName("debug") {
            assets.directories.add("$projectDir/schemas")
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

// Esquema de Room exportado y versionado en el repo (plan, sección 4).
room {
    schemaDirectory("$projectDir/schemas")
}

// Meta de cobertura del plan (sección 7): ≥ 80 % de líneas en `processing/`. El CI corre
// `koverVerifyProcessing`; `analysis/` se suma en F5, cuando exista.
kover {
    currentProject {
        createVariant("processing") { add("debug") }
    }
    reports {
        variant("processing") {
            filters { includes { packages("io.github.glfrancodev.gastos.processing") } }
            verify { rule("Cobertura de líneas en processing/") { minBound(80) } }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mlkit.text.recognition)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.assertk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

// Arnés JVM de evaluación de IA (F4, tarea 8): corre solo a mano, fuera de testDebugUnitTest y del CI.
// Reusa ExtractionPrompt, ExtractionRules y HttpOpenAiClient sobre samples/ con OPENAI_API_KEY del entorno.
tasks.register<JavaExec>("evaluateExtraction") {
    group = "verification"
    description =
        "Evalúa modelos de extracción contra OpenAI usando samples/ y OPENAI_API_KEY (solo a mano, fuera del CI)."

    // Toma el FileCollection armado por AGP para tests JVM (trae las tareas de compilación sin ejecutar testDebugUnitTest).
    classpath(tasks.named<Test>("testDebugUnitTest").get().classpath)
    mainClass.set("io.github.glfrancodev.gastos.evaluation.EvaluationHarnessMainKt")
    workingDir = rootProject.projectDir

    // OPENAI_API_KEY se lee solo del entorno dentro del proceso JVM, nunca por propiedades -P.
    systemProperty(
        "eval.defaultOutputDir",
        layout.buildDirectory.dir("reports/evaluation").get().asFile.absolutePath
    )
    listOf(
        "eval.samplesDir",
        "eval.models",
        "eval.effort",
        "eval.transcriptionModel",
        "eval.limit",
        "eval.reuseTranscript",
        "eval.outputDir",
        "eval.prices"
    ).forEach { key ->
        providers.gradleProperty(key).orNull?.let { systemProperty(key, it) }
    }
}
