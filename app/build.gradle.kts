import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val spotifyClientId = providers.gradleProperty("SPOTIFY_CLIENT_ID")
    .orElse(providers.environmentVariable("SPOTIFY_CLIENT_ID"))
    .getOrElse(local.getProperty("SPOTIFY_CLIENT_ID", ""))
require(spotifyClientId.isEmpty() || spotifyClientId.matches(Regex("[a-fA-F0-9]{32}"))) {
    "SPOTIFY_CLIENT_ID deve ser um Client ID Spotify de 32 caracteres hexadecimais."
}
configure<ApplicationExtension> {
    namespace = "com.kinderman.pudinzinho"
    compileSdk = 37
    ndkVersion = "27.2.12479018"
    defaultConfig {
        applicationId = "com.kinderman.pudinzinho"
        minSdk = 26
        targetSdk = 37
        versionCode = 6
        versionName = "0.1.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$spotifyClientId\"")
        buildConfigField("String", "SPOTIFY_REDIRECT_URI", "\"pudinzinho://callback\"")
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/edgetts/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    signingConfigs.getByName("debug") {
        val configuredKeystore = providers.environmentVariable("PUDINZINHO_DEBUG_KEYSTORE")
            .orElse(providers.gradleProperty("PUDINZINHO_DEBUG_KEYSTORE"))
            .orNull ?: local.getProperty("PUDINZINHO_DEBUG_KEYSTORE")?.takeIf { it.isNotBlank() }
        val fixedSigningRequired = providers.gradleProperty("PUDINZINHO_REQUIRE_FIXED_SIGNING")
            .map { it.toBoolean() }.getOrElse(false)
        check(!fixedSigningRequired || configuredKeystore?.let { rootProject.file(it).isFile } == true) {
            "A chave permanente do Pudinzinho é obrigatória para gerar APKs distribuíveis."
        }
        configuredKeystore?.let { rootProject.file(it) }?.takeIf { it.isFile }?.let { storeFile = it }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}
dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.nav3.ui)
    implementation(libs.nav3.runtime)
    implementation(libs.serialization)
    implementation(libs.coroutines)
    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.coil)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(files("libs/spotify-app-remote-release-0.8.0.aar"))
    debugImplementation(libs.compose.tooling)
    debugImplementation(libs.compose.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    androidTestUtil(libs.androidx.test.services)
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.espresso)
}
