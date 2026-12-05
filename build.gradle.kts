plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.kover) apply false
}

// Regras transversais de qualidade aplicadas a todos os subprojetos.
subprojects {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "org.jetbrains.kotlinx.kover")

    // Ferrostar 0.59 puxa kotlin-stdlib 2.3.x / coroutines 1.11, cujo
    // metadata 2.3.0 o kotlin-metadata-jvm do Hilt (max 2.2.0) nao le
    // no hiltJavaCompile. Forca as versoes que o projeto usa.
    configurations.all {
        resolutionStrategy {
            force("org.jetbrains.kotlin:kotlin-stdlib:2.2.21")
            force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.2.21")
            force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.2.21")
            force("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            force("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.10.2")
            force("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
            force("org.jetbrains.kotlinx:kotlinx-serialization-core:1.9.0")
            force("org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.9.0")
        }
    }

    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        config.setFrom(files(rootDir.resolve("config/detekt/detekt.yml")))
        buildUponDefaultConfig = true
    }
}
