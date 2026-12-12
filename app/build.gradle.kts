import java.util.Properties

plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val lyricEnv = Properties().apply {
    rootProject.file(".env").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun mProviderSetting(name: String, fallback: String): String {
    val value = providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
        ?: lyricEnv.getProperty(name)?.takeIf { it.isNotBlank() } ?: fallback
    require(value.length <= 256 && value.all { it.code in 32..126 && it != '"' && it != '\\' }) {
        "$name must contain printable configuration without quotes or backslashes."
    }
    return "\"$value\""
}
val spotifyClientId = providers.gradleProperty("SPOTIFY_CLIENT_ID")
    .orElse(providers.environmentVariable("SPOTIFY_CLIENT_ID"))
    .getOrElse(local.getProperty("SPOTIFY_CLIENT_ID", ""))
require(spotifyClientId.isEmpty() || spotifyClientId.matches(Regex("[a-fA-F0-9]{32}"))) {
    "SPOTIFY_CLIENT_ID deve ser um Client ID Spotify de 32 caracteres hexadecimais."
}
android {
    namespace = "com.kinderman.pudinzinho"
    compileSdk = 37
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
        buildConfigField("String", "M_PROVIDER_APP_ID",
            mProviderSetting("M_PROVIDER_APP_ID", "mac-ios-v2.0"))
        buildConfigField("String", "M_PROVIDER_APP_VERSION",
            mProviderSetting("M_PROVIDER_APP_VERSION", "10.1.1"))
        buildConfigField("String", "M_PROVIDER_USER_AGENT",
            mProviderSetting("M_PROVIDER_USER_AGENT",
                "\u004d\u0075\u0073\u0069\u0078\u006d\u0061\u0074\u0063\u0068/2025120901 CFNetwork/3860.300.31 Darwin/25.2.0"))
    }
    buildTypes {
        release {
            optimization {
                enable = true
            }
            proguardFiles("proguard-rules.pro")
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
    buildTypes.getByName("release").signingConfig = signingConfigs.getByName("debug")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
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
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.credentials)
    implementation(libs.credentials.google)
    implementation(libs.googleid)
    implementation(files("libs/spotify-app-remote-release-0.8.0.aar"))
    debugImplementation(libs.compose.tooling)
    debugImplementation(libs.compose.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
    androidTestUtil(libs.androidx.test.services)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.espresso)
}
