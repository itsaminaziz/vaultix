import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
  jacoco
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.vaultix.locker"
    minSdk = 26
    targetSdk = 36
    versionCode = 1
    versionName = "1.0.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    viewBinding = true
    buildConfig = true
    compose = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Vaultix dependencies with Jetpack Compose UI support.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  debugImplementation(libs.androidx.compose.ui.tooling)

  implementation(libs.androidx.appcompat)
  implementation(libs.google.material)
  implementation(libs.androidx.activity)
  implementation(libs.androidx.fragment)
  implementation(libs.androidx.constraintlayout)
  implementation(libs.androidx.recyclerview)
  implementation(libs.androidx.dynamicanimation)
  implementation(libs.androidx.viewpager2)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.profileinstaller)

  implementation(libs.androidx.lifecycle.runtime)
  implementation(libs.androidx.lifecycle.viewmodel)
  implementation(libs.androidx.lifecycle.livedata)
  implementation(libs.androidx.lifecycle.process)

  implementation(libs.androidx.room.runtime)
  annotationProcessor(libs.androidx.room.compiler)

  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)

  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)

  testImplementation(libs.junit)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.robolectric)

  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.runner)
}

extensions.configure(org.gradle.testing.jacoco.plugins.JacocoPluginExtension::class.java) {
  toolVersion = "0.8.12"
}

tasks.withType<Test>().configureEach {
  extensions.configure(org.gradle.testing.jacoco.plugins.JacocoTaskExtension::class.java) {
    isIncludeNoLocationClasses = true
    includes = listOf("com.example.*")
    excludes = listOf("jdk.internal.*")
  }
}

tasks.register<org.gradle.testing.jacoco.tasks.JacocoReport>("jacocoCoreLogicReport") {
  group = "Verification"
  description = "Generates JaCoCo HTML & XML line/branch coverage report for Vaultix core logic (excluding Android GUI classes)."
  mustRunAfter("testDebugUnitTest")

  reports {
    xml.required.set(true)
    html.required.set(true)
    html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco/coreLogic/html"))
    xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/coreLogic/report.xml"))
  }

  val coreClasses = fileTree(layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")) {
    include(
      "com/example/data/security/PinHasher*.class",
      "com/example/data/security/AttemptTracker*.class",
      "com/example/domain/VaultAnalytics*.class",
      "com/example/domain/exception/*.class",
      "com/example/domain/model/AutoLockTimeout*.class",
      "com/example/domain/model/VaultStorageStats*.class",
      "com/example/domain/model/ImportState*.class",
      "com/example/domain/model/VaultMediaItem*.class",
      "com/example/domain/model/MediaFilter*.class",
      "com/example/domain/model/MediaType*.class",
      "com/example/domain/model/ThemeMode*.class",
      "com/example/domain/model/FontMode*.class",
      "com/example/util/Formatters*.class"
    )
    exclude("**/AttemptTracker\$PrefsStorage.class")
  }

  classDirectories.setFrom(coreClasses)
  sourceDirectories.setFrom(files("src/main/java"))
  executionData.setFrom(files(layout.buildDirectory.file("jacoco/testDebugUnitTest.exec")))
}
