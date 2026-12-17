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
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "HADAF"

include(":app")
include(":core:designsystem")
include(":core:database")
include(":core:security")
include(":core:chronometry")
include(":domain:psychometrics")
include(":feature:home")
include(":feature:vision")
include(":feature:type")
include(":feature:read")
include(":feature:brain")
include(":feature:memory")
include(":feature:analytics")
include(":feature:assessment")
include(":feature:library")
include(":feature:settings")
include(":benchmark")
