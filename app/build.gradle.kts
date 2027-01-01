import java.util.zip.ZipFile

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.local.filemanager"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.realcgcristi.FenoX"
    minSdk = 24
    targetSdk = 37
    versionCode = 32
    versionName = "4.4"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  val supported = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
  val abi = providers.gradleProperty("fenoxAbi").orNull
  if (abi != null) require(abi in supported)
  defaultConfig.ndk.abiFilters += abi?.let { setOf(it) } ?: supported
  if (providers.gradleProperty("fenoxLean").orNull == "true") {
    androidResources.ignoreAssetsPatterns.add("ron.traineddata.xz")
  }

  androidResources.noCompress += listOf("flac", "xz")
  bundle.language.enableSplit = false

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = true
    buildConfig = false
    shaders = false
  }

  packaging {
    jniLibs.useLegacyPackaging = true
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
      merges += "/META-INF/{LICENSE.txt,NOTICE.txt,LICENSE.md}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

abstract class PhotoModel : DefaultTask() {
  @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
  abstract val archive: RegularFileProperty
  @get:OutputDirectory abstract val destination: DirectoryProperty

  @TaskAction fun extract() {
    val directory = destination.get().asFile.apply { mkdirs() }
    fun ZipFile.copy(name: String, output: File) {
      getInputStream(getEntry(name)).use { source -> output.outputStream().use { source.copyTo(it) } }
    }
    val model = directory.resolve("photo.model")
    ZipFile(archive.get().asFile).use {
      it.copy("assets/mlkit_label_default_model/mobile_ica_8bit_with_metadata_tflite", model)
    }
    ZipFile(model).use {
      it.copy("0-labels-en.txt", directory.resolve("photo.labels"))
      it.copy("0-score-calibration.txt", directory.resolve("photo.calibration"))
    }
  }
}

val images = configurations.create("photoModel") { isTransitive = false }
androidComponents.onVariants { variant ->
  val task = tasks.register<PhotoModel>("extract${variant.name.replaceFirstChar { it.uppercase() }}PhotoModel") {
    archive.set(layout.file(images.elements.map { it.single().asFile }))
  }
  variant.sources.assets?.addGeneratedSourceDirectory(task, PhotoModel::destination)
}

dependencies {
  implementation("com.github.topjohnwu.libsu:service:6.0.0")
  implementation("dev.rikka.shizuku:api:13.1.5")
  implementation("dev.rikka.shizuku:provider:13.1.5")
  implementation("com.google.mlkit:translate:17.0.3")
  implementation("com.google.android.gms:play-services-cast-framework:23.0.0")
  implementation("androidx.mediarouter:mediarouter:1.8.1")
  implementation("me.zhanghai.android.libarchive:library:1.1.7")
  implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
  implementation("androidx.work:work-runtime:2.12.0")
  implementation("com.google.re2j:re2j:1.8")
  implementation("org.eclipse.jgit:org.eclipse.jgit:6.10.1.202505221210-r")
  implementation("com.github.bumptech.glide:gifencoder-integration:4.16.0")
  implementation("com.google.zxing:core:3.5.3")
  add(images.name, "com.google.mlkit:image-labeling:17.0.9@aar")
  implementation("com.google.crypto.tink:tink-android:1.24.0")
  implementation("net.lingala.zip4j:zip4j:2.11.5")
  implementation("androidx.exifinterface:exifinterface:1.4.2")
  implementation("io.noties.markwon:core:4.6.2")
  implementation("io.noties.markwon:ext-tables:4.6.2")
  implementation("io.noties.markwon:ext-strikethrough:4.6.2")
  implementation("com.hierynomus:smbj:0.15.0")
  implementation("com.github.mwiede:jsch:2.28.10")
  implementation("org.bouncycastle:bcprov-jdk18on:1.87")
  implementation("org.bouncycastle:bcpkix-jdk18on:1.87")
  implementation("com.tom-roush:pdfbox-android:2.0.27.0") {
    exclude(group = "org.bouncycastle")
  }
  implementation("androidx.window:window:1.5.1")
  coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
  implementation("commons-net:commons-net:3.13.0")
  implementation("org.apache.commons:commons-compress:1.28.0")
  implementation("com.github.junrar:junrar:8.1.2")
  implementation("org.tukaani:xz:1.13")
  implementation("com.squareup.okhttp3:okhttp:5.3.2")
  implementation("dev.snipme:highlights:1.1.0")
  implementation("io.github.kyant0:backdrop:2.0.1")
  implementation("io.github.kyant0:taglib:1.0.6")
  implementation("com.alphacephei:vosk-android:0.3.75@aar")
  implementation("net.java.dev.jna:jna:5.18.1@aar")

  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation("androidx.compose.material:material-icons-extended")
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Media playback (local files only)
  implementation(libs.androidx.media3.exoplayer)
  implementation("androidx.media3:media3-transformer:${libs.versions.media3.get()}")
  implementation("androidx.media3:media3-effect:${libs.versions.media3.get()}")
  implementation("io.put:media3-ffmpeg-decoder:1.11.2+1")
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.inspector)
  implementation(libs.androidx.media3.session)
}
