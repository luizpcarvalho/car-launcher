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
        // Variante do TomTom SDK (complete/extended) — mesma estrategia do app.
        missingDimensionStrategy("tomtom-sdk-version", "complete")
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

    implementation(libs.maplibre.android.sdk)
    implementation(libs.tomtom.sdk.init)
    implementation(libs.tomtom.maps.compose.premium)
    // Mapa onboard de exemplo (assets/sample-map/{map,keystore}.zip no APK).
    implementation(libs.tomtom.datamanagement.nds.sample.map)
    // SPIKE feat/organic-maps: engine Organic Maps all-in-one (mapa, busca,
    // download de regiao, rota). AAR de terceiros — SDK oficial nao publicado.
    implementation(libs.organicmaps.sdk)
    implementation(libs.organicmaps.sdk.location.core)
    implementation(libs.androidx.documentfile)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)

    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
