plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  id("org.jetbrains.kotlin.plugin.serialization") version "2.1.0"
  alias(libs.plugins.detekt)
}

android {
  namespace = "io.github.immaghzbad.aetherst"
  // Lint policy: a dependency/SDK/Gradle upgrade is a deliberate, tested step (toolchain bumps mid-round
  // break the build), so "newer version available" findings are tracked, not gating. Everything else gates.
  lint {
    lintConfig = rootProject.layout.projectDirectory.file("config/lint/lint.xml")
    abortOnError = true
    warningsAsErrors = false
    checkDependencies = false
  }
  compileSdk = 36

  defaultConfig {
    applicationId = "io.github.immaghzbad.aetherst"
    // Preview build installs next to the Play/release app: a distinct package id and launcher
    // label, same namespace (class names, FileProvider authority and widget actions are unchanged).
    applicationIdSuffix = ".preview"
    minSdk = 26
    targetSdk = 36
    versionCode = 31
    versionName = "1.17.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    externalNativeBuild {
      ndkBuild {
        abiFilters("armeabi-v7a", "arm64-v8a", "x86_64")
      }
    }
  }

  externalNativeBuild {
    ndkBuild {
      path = file("src/main/cpp/Android.mk")
    }
  }

  ndkVersion = "30.0.15729638"

  signingConfigs {
    create("release") {
      storeFile = if (System.getenv("KEYSTORE_FILE") != null) file(System.getenv("KEYSTORE_FILE")) else file("$rootDir/app/src/main/release.jks")
      storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "aether_password"
      keyAlias = System.getenv("KEY_ALIAS") ?: "aether_key"
      keyPassword = System.getenv("KEY_PASSWORD") ?: "aether_password"
      enableV1Signing = true
      enableV2Signing = true
      enableV3Signing = true
      enableV4Signing = true
    }
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug { }
  }

  splits {
    abi {
      isEnable = true
      reset()
      include("armeabi-v7a", "arm64-v8a", "x86_64")
      isUniversalApk = true
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  kotlin {
    compilerOptions {
      jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  testOptions { unitTests { isIncludeAndroidResources = true } }

  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
  }
}

// Compose compiler reports: which composables/params are stable, restartable, skippable — written to
// build/compose_compiler/ on every compile; the CI quality job parses them (scripts/quality/compose_score.py).
composeCompiler {
  reportsDestination = layout.buildDirectory.dir("compose_compiler")
  metricsDestination = layout.buildDirectory.dir("compose_compiler")
  stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("config/compose/stability.conf"))
}

dependencies {
  detektPlugins("io.gitlab.arturbosch.detekt:detekt-formatting:1.23.8")
  implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))
  implementation(project(":composeApp"))
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.converter.moshi)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}

// ---- quality gates (the CI "quality" job runs these and fails under the thresholds in scripts/quality/)

detekt {
  buildUponDefaultConfig = true
  allRules = false
  config.setFrom(rootProject.layout.projectDirectory.file("config/detekt/detekt.yml"))
  source.setFrom(
    files(
      "src/main/java",
      "../composeApp/src/commonMain/kotlin",
      "../composeApp/src/androidMain/kotlin",
    ),
  )
  parallel = true
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
  jvmTarget = "11"
  reports {
    xml.required.set(true)
    xml.outputLocation.set(file("${layout.buildDirectory.get()}/reports/detekt/detekt.xml"))
    html.required.set(true)
    html.outputLocation.set(file("${layout.buildDirectory.get()}/reports/detekt/detekt.html"))
    txt.required.set(true)
    txt.outputLocation.set(file("${layout.buildDirectory.get()}/reports/detekt/detekt.txt"))
    sarif.required.set(true)
    sarif.outputLocation.set(file("${layout.buildDirectory.get()}/reports/detekt/detekt.sarif"))
  }
}

tasks.register("qualityDetekt") {
  group = "verification"
  description = "Static analysis of the Kotlin sources (strict: maxIssues 0, warnings as errors)."
  dependsOn("detekt")
}
