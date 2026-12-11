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

rootProject.name = "DYNOVA"

include(":app")
include(":core")
include(":domain")
include(":designsystem")
include(":settings")
include(":data")
include(":permissions")
include(":media")
include(":notifications")
include(":battery")
include(":overlay")
include(":presentation")
include(":testing")
