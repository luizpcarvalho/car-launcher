plugins {
    alias(libs.plugins.kotlin.jvm)
}

// Modulo Kotlin/JVM puro: bytecode JVM 1.8 (default), compativel com Android via D8.
// Sem toolchain explicita: usa a JVM que roda o Gradle (17 na CI, 21 local).

dependencies {
    api(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}

tasks.test {
    useJUnit()
}
