import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.security.MessageDigest
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val releaseKeystorePropertiesFile = rootProject.file("keystore.properties")
val releaseKeystoreProperties = Properties().apply {
  if (releaseKeystorePropertiesFile.exists()) {
    releaseKeystorePropertiesFile.inputStream().use { load(it) }
  }
}

android {
  namespace = "com.clawdbridge.app"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.clawdbridge.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 12
    versionName = "2.3.0-test.1"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val envPath = System.getenv("KEYSTORE_PATH")?.trim().orEmpty()
      val propPath = releaseKeystoreProperties.getProperty("storeFile")?.trim().orEmpty()
      val candidateFile = when {
        envPath.isNotEmpty() -> rootProject.file(envPath)
        propPath.isNotEmpty() -> rootProject.file(propPath)
        else -> rootProject.file("signing/clawdbridge-release.jks")
      }
      if (candidateFile.exists()) {
        storeFile = candidateFile
        storePassword = System.getenv("KEYSTORE_PASSWORD")
          ?: System.getenv("STORE_PASSWORD")
          ?: releaseKeystoreProperties.getProperty("storePassword")
        keyAlias = System.getenv("KEY_ALIAS")
          ?: releaseKeystoreProperties.getProperty("keyAlias")
          ?: "clawdbridge-release"
        keyPassword = System.getenv("KEY_PASSWORD")
          ?: releaseKeystoreProperties.getProperty("keyPassword")
      } else {
        storeFile = file("${rootDir}/debug.keystore")
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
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
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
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

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.ui)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  // testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

tasks.register("exportMainApk") {
  dependsOn("assembleDebug")
  val srcApk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
  val destApk = rootProject.layout.projectDirectory.file("ClawdBridge.apk")
  inputs.file(srcApk)
  outputs.file(destApk)
  doLast {
    srcApk.get().asFile.copyTo(destApk.asFile, overwrite = true)
  }
}

tasks.register("exportReleaseApk") {
  dependsOn("assembleRelease")
  val vName = android.defaultConfig.versionName ?: "release"
  val releaseFileName = "ClawdBridge-v${vName}-release.apk"
  val srcApk = layout.buildDirectory.file("outputs/apk/release/app-release.apk")
  val destDir = rootProject.layout.projectDirectory.dir("release")
  val destApk = destDir.file(releaseFileName)
  val destSha = destDir.file("${releaseFileName}.sha256")
  inputs.file(srcApk)
  outputs.files(destApk, destSha)
  doLast {
    val apkFile = srcApk.get().asFile
    val outApkFile = destApk.asFile
    outApkFile.parentFile.mkdirs()
    apkFile.copyTo(outApkFile, overwrite = true)

    val digest = MessageDigest.getInstance("SHA-256")
    outApkFile.inputStream().use { input ->
      val buf = ByteArray(16 * 1024)
      while (true) {
        val read = input.read(buf)
        if (read == -1) break
        digest.update(buf, 0, read)
      }
    }
    val hex = digest.digest().joinToString("") { byteVal -> "%02x".format(byteVal) }
    destSha.asFile.writeText("$hex  $releaseFileName\n", Charsets.UTF_8)
  }
}
