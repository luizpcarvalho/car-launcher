plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "app.carlauncher.feature.map"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:common"))
    api(project(":core:ui"))
    api(project(":core:location"))
    api(project(":core:data"))

    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.ui.tooling.preview)
    api(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.lifecycle.viewmodel.compose)
    api(libs.androidx.activity.compose)

    // Mapa onboard de exemplo (assets/sample-map/{map,keystore}.zip no APK).
    // SPIKE feat/organic-maps: engine Organic Maps all-in-one (mapa, busca,
    // download de regiao, rota). AAR de terceiros — SDK oficial nao publicado.
    api(libs.organicmaps.sdk)
    api(libs.organicmaps.sdk.location.core)
    // TTS embarcado (sherpa-onnx + Piper pt-BR): voz de navegacao sem
    // depender do engine TTS do sistema — a ROM da TS18 nao tem um
    // confiavel. Artefatos em third_party/maven (releases GitHub).
    implementation("com.k2fsa.sherpa.onnx:sherpa-onnx-android:2.0.3")
    implementation("com.github.csukuangfj.piper-phonemize:piper-phonemize:1.6.1")
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)

    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
