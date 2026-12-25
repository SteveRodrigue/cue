plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "app.cue.tv"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.cue.tv"
        minSdk = 28
        targetSdk = 35
        // Combined test build: raise both numbers for every APK (this branch never goes upstream)
        versionCode = 12
        versionName = "1.0.0-dev.12"
        // Preselection fallback for the first-run country choice: -Pcue.country=US (ISO 3166-1 alpha-2; empty = none)
        val country = (project.findProperty("cue.country") as String? ?: "").uppercase().filter { it.isLetter() }
        buildConfigField("String", "COUNTRY", "\"$country\"")
        // Preselected services for that country: -Pcue.providers=nfx,dnp,hlu (JustWatch short names; empty = the country's default list)
        val providers = (project.findProperty("cue.providers") as String? ?: "").lowercase().filter { it.isLetterOrDigit() || it == ',' }
        buildConfigField("String", "PROVIDERS", "\"$providers\"")
    }
    // Optional release key from the environment (CUE_KEYSTORE, CUE_KEYSTORE_PASSWORD); without it, the debug key is used
    val releaseKeystore = System.getenv("CUE_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) create("release") {
            storeFile = releaseKeystore
            storePassword = System.getenv("CUE_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("CUE_KEY_ALIAS") ?: "cue"
            keyPassword = System.getenv("CUE_KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}
dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
