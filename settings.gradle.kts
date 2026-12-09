pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // AARs de terceiros versionados no repo (TTS embarcado sherpa-onnx
        // + piper-phonemize — releases do GitHub, sem publicacao Maven).
        maven { url = uri("$rootDir/third_party/maven") }
    }
}

rootProject.name = "car-launcher"

include(
    ":app",
    ":core:model",
    ":core:common",
    ":core:data",
    ":core:location",
    ":core:ui",
    ":feature:launcher",
    ":feature:dashboard",
    ":feature:media",
    ":feature:map",
    ":feature:navigation",
    ":feature:settings",
    ":baselineprofile",
)
