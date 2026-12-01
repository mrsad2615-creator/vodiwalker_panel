// HADAF — root build script.
// Every plugin version is declared in gradle/libs.versions.toml. Do not add hard-coded versions here.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
