import org.gradle.api.artifacts.result.ResolvedComponentResult
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.baselineprofile)
}

// applicationId provisorio registrado em docs/adr/0002-app-id-e-sdk.md.
// O dono pode trocar; trocar exige atualizar {APP_ID} nos scripts e docs.
val appId = "app.carlauncher"

// Etapa 14 (14.1): assinatura release opcional via keystore.properties
// na raiz (NUNCA comitar — ver docs/manual-do-dono.md §3).
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps =
    if (keystorePropsFile.exists()) {
        Properties().apply { keystorePropsFile.inputStream().use { load(it) } }
    } else {
        null
    }

android {
    namespace = appId
    compileSdk = 36

    defaultConfig {
        applicationId = appId
        minSdk = 26
        targetSdk = 36
        versionCode = 14
        versionName = "0.14.0"
        // ABIs com bibliotecas nativas (Organic Maps SDK).
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        ndkVersion = "26.1.10909125"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("online") {
            dimension = "distribution"
            // Unica variante: permite atualizar o cache de clima no inicio do boot.
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (keystoreProps != null) {
                signingConfig =
                    signingConfigs.create("release") {
                        storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                        storePassword = keystoreProps.getProperty("storePassword")
                        keyAlias = keystoreProps.getProperty("keyAlias")
                        keyPassword = keystoreProps.getProperty("keyPassword")
                    }
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Organic Maps SDK exige acesso direto a mapas/fontes/poligonos
    // compactados (requisito do AAR — ver android/sdk/README.md upstream).
    androidResources {
        noCompress += listOf("png", "mwm", "ttf", "packed_polygons.bin", "onnx")
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        // local.properties e um arquivo local de desenvolvimento (sdk.dir),
        // nunca empacotado no APK; o check PropertyEscape e um falso positivo aqui.
        disable += "PropertyEscape"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// RNF-05: proibe SDKs de analytics, anuncios e crash reporting remoto.
// Verifica os modulos externos resolvidos no grafo de dependencias da
// unica variante online (resolutionResult evita ambiguidade de artefatos AAR).
abstract class VerifyNoTelemetryTask : DefaultTask() {
    @get:Input
    abstract val moduleIds: ListProperty<String>

    @TaskAction
    fun verify() {
        val denylist =
            listOf(
                Regex("""firebase-.*"""),
                Regex(""".*analytics.*""", RegexOption.IGNORE_CASE),
                Regex(""".*crashlytics.*""", RegexOption.IGNORE_CASE),
                Regex(""".*ads.*""", RegexOption.IGNORE_CASE),
                Regex(""".*advertising.*""", RegexOption.IGNORE_CASE),
                Regex("""io\.coillte\..*"""),
                Regex("""com\.appsflyer\..*"""),
                Regex("""com\.adjust\..*"""),
            )
        val offenders =
            moduleIds
                .get()
                .filter { id -> denylist.any { it.containsMatchIn(id) } }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                "RNF-05 violado: dependencias proibidas detectadas:\n" +
                    offenders.joinToString("\n"),
            )
        }
    }
}

val verifyNoTelemetry =
    tasks.register<VerifyNoTelemetryTask>("verifyNoTelemetry") {
        group = "verification"
        description = "Falha se alguma dependencia de runtime for de analytics/ads/crash reporting."
    }

// Resolve o grafo uma unica vez, apos todos os projetos avaliados, e injeta
// a lista simples de "grupo:modulo" como input serializavel da task.
gradle.projectsEvaluated {
    val ids =
        configurations
            .named("onlineReleaseRuntimeClasspath")
            .get()
            .incoming
            .resolutionResult
            .allComponents
            .filterIsInstance<ResolvedComponentResult>()
            .mapNotNull { it.moduleVersion?.let { v -> "${v.group}:${v.module}" } }
            .distinct()
            .sorted()
    verifyNoTelemetry.configure { moduleIds.set(ids) }
}

tasks.matching { it.name == "check" }.configureEach {
    dependsOn("verifyNoTelemetry")
}

dependencies {
    coreLibraryDesugaring(libs.androidx.desugar.jdk.libs)
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:location"))
    implementation(project(":core:ui"))
    implementation(project(":feature:launcher"))
    implementation(project(":feature:dashboard"))
    implementation(project(":feature:media"))
    implementation(project(":feature:map"))
    implementation(project(":feature:navigation"))
    implementation(project(":feature:settings"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)

    // Baseline Profile (Sprint 3): perfil gerado pelo modulo
    // :baselineprofile e instalado pelo profileinstaller (o plugin
    // adiciona a dependencia automaticamente).
    baselineProfile(project(":baselineprofile"))

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}

// O plugin androidx.baselineprofile cria as variantes
// nonMinifiedRelease/benchmarkRelease com um srcDir invalido
// ("provider(?)"). No Kotlin source set isso derrubava o KSP
// (InvalidPathException); no Android source set quebra ktlint/detekt.
// Fontes identicos aos de release (ja verificados): desativamos as
// verificacoes estaticas so nessas variantes.
afterEvaluate {
    val kotlinExt =
        extensions.findByName("kotlin") as? org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
    kotlinExt
        ?.target
        ?.compilations
        ?.filter {
            it.name.contains("NonMinified", ignoreCase = true) ||
                it.name.contains("Benchmark", ignoreCase = true)
        }?.forEach { c ->
            c.allKotlinSourceSets.forEach { ss ->
                val dirs = ss.kotlin.srcDirs.filterNot { "provider" in it.path }
                if (dirs.size != ss.kotlin.srcDirs.size) {
                    ss.kotlin.setSrcDirs(dirs)
                }
            }
        }
}

tasks.configureEach {
    if (
        name.contains("NonMinifiedRelease") || name.contains("BenchmarkRelease")
    ) {
        if (name.startsWith("ktlint") || name.startsWith("runKtlint") || name.startsWith("detekt")) {
            enabled = false
        }
    }
}
