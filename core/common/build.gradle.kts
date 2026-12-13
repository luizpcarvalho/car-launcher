plugins {
    alias(libs.plugins.kotlin.jvm)
}

// Modulo Kotlin/JVM puro: bytecode JVM 1.8 (default), compativel com Android via D8.
// Sem toolchain explicita: usa a JVM que roda o Gradle (17 na CI, 21 local).

dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.core)
    // org.json e provido pelo framework Android em runtime; compileOnly
    // basta para compilar/testar este modulo JVM puro.
    compileOnly(libs.org.json)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnit()
}
