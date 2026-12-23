plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.dynova.testing"
    compileSdk = 35
    defaultConfig { minSdk = 29 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                // Robolectric's default repo1 endpoint is intermittently unavailable on CI.
                // Maven Central's canonical endpoint hosts the same signed android-all artifacts.
                it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
                it.maxHeapSize = "2048m"
            }
        }
    }
}

dependencies {
    api(project(":domain"))
    implementation(project(":core"))
    implementation(project(":designsystem"))
    implementation(project(":settings"))
    implementation(project(":data"))
    implementation(project(":permissions"))
    implementation(project(":media"))
    implementation(project(":notifications"))
    implementation(project(":battery"))
    implementation(project(":overlay"))
    implementation(project(":presentation"))

    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.7.4")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation(libs.androidx.datastore.preferences)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
