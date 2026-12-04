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
