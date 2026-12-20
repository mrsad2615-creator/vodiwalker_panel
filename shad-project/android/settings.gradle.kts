pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "ShadIndependentPreview"
include(":app", ":core:model", ":core:domain", ":core:data", ":core:designsystem", ":feature:home", ":feature:messages")
