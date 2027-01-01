pluginManagement {
    includeBuild("build-logic")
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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "Kailua"
include(":core:nmea")
include(":core:domain")
include(":core:data")
include(":core:testing")
include(":core:ui")
include(":feature:instruments")
include(":feature:navionics")
include(":feature:panel")
include(":feature:status")
include(":feature:logs")
include(":feature:settings")
include(":feature:river")
include(":feature:forecasts")
include(":feature:trips")
include(":feature:update")
include(":app")
include(":ci:navionics")
