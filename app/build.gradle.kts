import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

fun resolveBackendBaseUrl(): String {
  val resolved = run {
    val fromEnv = providers.environmentVariable("BACKEND_BASE_URL").orNull?.trim().orEmpty()
    if (fromEnv.isNotEmpty()) return@run fromEnv

    val fromProp = providers.gradleProperty("BACKEND_BASE_URL").orNull?.trim().orEmpty()
    if (fromProp.isNotEmpty()) return@run fromProp

    val dotEnvFile = rootProject.layout.projectDirectory.file(".env").asFile
    if (dotEnvFile.exists()) {
      dotEnvFile.readLines().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
          val idx = trimmed.indexOf('=')
          if (idx > 0 && trimmed.substring(0, idx).trim() == "BACKEND_BASE_URL") {
            return@run trimmed.substring(idx + 1).trim()
              .removeSurrounding("\"")
              .removeSurrounding("'")
              .trim()
          }
        }
      }
    }
    ""
  }
  val isReleasePackageTask = gradle.startParameter.taskNames.any { task ->
    val lower = task.lowercase()
    lower.contains("assemblerelease") ||
      lower.contains("bundlerelease") ||
      lower.contains("packagerelease") ||
      lower.contains("signrelease") ||
      lower.contains("publishrelease")
  }
  if (isReleasePackageTask) {
    if (resolved.isEmpty()) {
      throw GradleException(
        "Production release build blocked: BACKEND_BASE_URL is missing or empty. " +
          "Set your production HTTPS Cloudflare Worker URL before building a Release APK/AAB."
      )
    }
    if (!resolved.startsWith("https://", ignoreCase = true)) {
      throw GradleException(
        "Production release build blocked: BACKEND_BASE_URL must use HTTPS for release builds."
      )
    }
  }
  return resolved
}

fun resolveAdMobAppId(): String {
  val testAppId = "ca-app-pub-3940256099942544~3347511713"
  val appIdPattern = Regex("^ca-app-pub-\\d{16}~\\d{10}$")

  val isReleasePackageTask = gradle.startParameter.taskNames.any { task ->
    val lower = task.lowercase()
    lower.contains("assemblerelease") ||
      lower.contains("bundlerelease") ||
      lower.contains("packagerelease") ||
      lower.contains("signrelease") ||
      lower.contains("publishrelease")
  }

  val candidates = listOfNotNull(
    providers.environmentVariable("ADMOB_APP_ID").orNull?.trim(),
    providers.gradleProperty("ADMOB_APP_ID").orNull?.trim(),
    run {
      val dotEnvFile = rootProject.layout.projectDirectory.file(".env").asFile
      if (dotEnvFile.exists()) {
        dotEnvFile.readLines().firstNotNullOfOrNull { line ->
          val trimmed = line.trim()
          if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
            val idx = trimmed.indexOf('=')
            if (idx > 0 && trimmed.substring(0, idx).trim() == "ADMOB_APP_ID") {
              trimmed.substring(idx + 1).trim().removeSurrounding("\"").removeSurrounding("'").trim()
            } else null
          } else null
        }
      } else null
    }
  )

  val configured = candidates.firstOrNull { it.isNotEmpty() }
  if (configured != null && appIdPattern.matches(configured)) {
    if (isReleasePackageTask && configured == testAppId) {
      throw GradleException(
        "Production release build blocked: ADMOB_APP_ID is set to Google's test App ID ($testAppId). " +
          "Set your real production AdMob App ID (ca-app-pub-16digits~10digits)."
      )
    }
    return configured
  }

  if (isReleasePackageTask) {
    val reason = when {
      configured == null -> "ADMOB_APP_ID is missing or empty."
      configured.contains('/') -> "ADMOB_APP_ID contains '/' (looks like an Ad Unit ID instead of an App ID with '~')."
      else -> "ADMOB_APP_ID ('$configured') does not match required format ca-app-pub-16digits~10digits."
    }
    throw GradleException(
      "Production release build blocked: $reason Refusing to fall back to Google's test App ID."
    )
  }

  if (configured != null) {
    logger.warn("ADMOB_APP_ID is malformed ('$configured'). Falling back to Google test App ID for non-release build.")
  } else {
    logger.lifecycle("ADMOB_APP_ID not set; using Google test App ID for non-release manifest placeholder.")
  }
  return testAppId
}

fun toJavaStringLiteral(value: String): String {
  val escaped = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
    .replace("\r", "")
    .replace("\n", "")
  return "\"$escaped\""
}

fun resolveOptionalDebugSetting(key: String): String {
  val fromEnv = providers.environmentVariable(key).orNull?.trim().orEmpty()
  if (fromEnv.isNotEmpty()) return fromEnv
  val fromProp = providers.gradleProperty(key).orNull?.trim().orEmpty()
  if (fromProp.isNotEmpty()) return fromProp
  val dotEnvFile = rootProject.layout.projectDirectory.file(".env").asFile
  if (dotEnvFile.exists()) {
    dotEnvFile.readLines().forEach { line ->
      val trimmed = line.trim()
      if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
        val idx = trimmed.indexOf('=')
        if (idx > 0 && trimmed.substring(0, idx).trim() == key) {
          return trimmed.substring(idx + 1).trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .trim()
        }
      }
    }
  }
  return ""
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.bcparena.qzkmvx"
    minSdk = 24
    targetSdk = 36
    versionCode = 3
    versionName = "1.1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildConfigField("String", "BACKEND_BASE_URL", toJavaStringLiteral(resolveBackendBaseUrl()))
    manifestPlaceholders["admobAppId"] = resolveAdMobAppId()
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
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
      // Strictly debug-only URL pointing to the separate dev Worker; NEVER embed shared secrets in the APK.
      buildConfigField("String", "DEV_TEST_BACKEND_URL", toJavaStringLiteral(resolveOptionalDebugSetting("DEV_TEST_BACKEND_URL")))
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
  ignoreList.add("BACKEND_BASE_URL")
  ignoreList.add("DEV_TEST_BACKEND_URL")
  ignoreList.add("DEV_TEST_AD_SECRET")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.ERROR }

tasks.matching { it.name.contains("GoogleServices") }.configureEach {
  val gsFile = layout.projectDirectory.file("google-services.json").asFile
  doFirst {
    if (!gsFile.exists()) {
      throw GradleException(
        "Missing app/google-services.json. Local dev: place your Firebase google-services.json inside app/. " +
          "GitHub Actions: configure the GOOGLE_SERVICES_JSON_BASE64 repository secret. See docs/FIREBASE_SETUP.md."
      )
    }
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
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
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.messaging)
  implementation(libs.firebase.analytics)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.playintegrity)
  debugImplementation(libs.firebase.appcheck.debug)
  implementation(libs.play.services.ads)
  implementation(libs.unity.ads)
  implementation(libs.meta.audience.network)
  implementation(libs.play.review.ktx)
  implementation(libs.installreferrer)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
