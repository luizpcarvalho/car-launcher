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
        // TomTom Maps & Navigation SDK (docs.tomtom.com/navigation/android)
        maven { url = uri("https://repositories.tomtom.com/artifactory/maven") }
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
    ":feature:routing",
    ":feature:search",
    ":feature:navigation",
    ":feature:settings",
)
