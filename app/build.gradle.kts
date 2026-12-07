import org.gradle.api.artifacts.result.ResolvedComponentResult
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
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

// API key do TomTom Maps & Navigation SDK — vem de local.properties
// (gitignored), nunca commitada. Vazia => BuildConfig com string vazia.
val localPropsFile = rootProject.file("local.properties")
val localProps =
    Properties().apply {
        if (localPropsFile.exists()) localPropsFile.inputStream().use { load(it) }
    }
val tomtomApiKey = localProps.getProperty("tomtomApiKey", "")

android {
    namespace = appId
    compileSdk = 36

    defaultConfig {
        applicationId = appId
        minSdk = 26
        targetSdk = 36
        versionCode = 14
        versionName = "0.14.0"
        // TomTom SDK: ABIs suportadas e NDK exigido (docs.tomtom.com v2.7.2)
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        ndkVersion = "26.1.10909125"
        // Flavor do SDK TomTom (complete = turno guiado completo; extended
        // exige credenciais Artifactory — ver docs.tomtom.com project-setup)
        missingDimensionStrategy("tomtom-sdk-version", "complete")
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("offline") {
            dimension = "distribution"
            // RNF-01: esta variante NAO declara android.permission.INTERNET.
            // A verificacao e feita pela task verifyOfflineManifest (ver abaixo).
        }
        create("online") {
            dimension = "distribution"
            // Usada somente para o recurso opcional de clima (RF-14).
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "TOMTOM_API_KEY", "\"$tomtomApiKey\"")
        }
        release {
            buildConfigField("String", "TOMTOM_API_KEY", "\"$tomtomApiKey\"")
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
        noCompress += listOf("png", "mwm", "ttf", "packed_polygons.bin")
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

// RNF-01: falha o build se o manifest mesclado de qualquer variante `offline`
// contiver a permissao INTERNET. Roda como parte de `check`.
abstract class VerifyOfflineManifestTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mergedManifests: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val offenders = mutableListOf<String>()
        mergedManifests.files
            .filter { it.name == "AndroidManifest.xml" }
            .filter { "offline" in it.invariantSeparatorsPath.lowercase() }
            .forEach { manifest ->
                val factory =
                    javax.xml.parsers.DocumentBuilderFactory
                        .newInstance()
                factory.isNamespaceAware = false
                val doc = factory.newDocumentBuilder().parse(manifest)
                val usesPermissions = doc.getElementsByTagName("uses-permission")
                for (i in 0 until usesPermissions.length) {
                    val name =
                        usesPermissions
                            .item(i)
                            .attributes
                            ?.getNamedItem("android:name")
                            ?.nodeValue
                    if (name == "android.permission.INTERNET") {
                        offenders += "${manifest.path}: declara android.permission.INTERNET"
                    }
                }
            }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                "RNF-01 violado: a variante offline nao pode usar INTERNET.\n" +
                    offenders.joinToString("\n"),
            )
        }
    }
}

val verifyOfflineManifest =
    tasks.register<VerifyOfflineManifestTask>("verifyOfflineManifest") {
        group = "verification"
        description = "Falha se o manifest mesclado da variante offline declarar INTERNET."
        // Garante que os manifests mesclados existam antes da verificacao.
        dependsOn(tasks.matching { it.name.startsWith("processOffline") && it.name.endsWith("Manifest") })
        // Somente os subdiretorios das variantes offline — evita dependencias
        // implicitas com saidas de tasks nao relacionadas.
        mergedManifests.from(
            fileTree(layout.buildDirectory.dir("intermediates/merged_manifest/offlineDebug")),
            fileTree(layout.buildDirectory.dir("intermediates/merged_manifest/offlineRelease")),
            fileTree(layout.buildDirectory.dir("intermediates/merged_manifests/offlineDebug")),
            fileTree(layout.buildDirectory.dir("intermediates/merged_manifests/offlineRelease")),
        )
    }

tasks.matching { it.name == "check" }.configureEach {
    dependsOn(verifyOfflineManifest)
}

// RNF-05: proibe SDKs de analytics, anuncios e crash reporting remoto.
// Verifica os modulos externos resolvidos no grafo de dependencias da
// variante offline (resolutionResult evita a ambiguidade de artefatos AAR).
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
            .named("offlineReleaseRuntimeClasspath")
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
    implementation(project(":feature:routing"))
    implementation(project(":feature:search"))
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
    implementation(libs.tomtom.sdk.init)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
