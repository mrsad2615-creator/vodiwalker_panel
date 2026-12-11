plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.dynova.island"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.dynova.island"
        minSdk = 29
        targetSdk = 35
        versionCode = 645
        versionName = "6.4.5-alpha.1"
        resourceConfigurations += listOf("en", "fa")
    }

    signingConfigs {
        val keystoreFile = rootProject.file("keystore/dynova-release.jks")
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = keystoreFile
                storePassword = System.getenv("DYNOVA_KEYSTORE_PASS")
                keyAlias = "dynova"
                keyPassword = System.getenv("DYNOVA_KEY_PASS")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // Separate package so this motion preview can coexist with earlier installations.
            applicationIdSuffix = ".motion202612"
            versionCode = 646
            versionNameSuffix = "-motion-preview"
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            val releaseSigning = signingConfigs.findByName("release")
            signingConfig = releaseSigning
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":domain"))
    implementation(project(":designsystem"))
    implementation(project(":settings"))
    implementation(project(":data"))
    implementation(project(":permissions"))
    implementation(project(":media"))
    implementation(project(":notifications"))
    implementation(project(":battery"))
    implementation(project(":overlay"))
    implementation(project(":presentation"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.service)
}
