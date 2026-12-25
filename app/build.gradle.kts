import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.cefit.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cefit.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.2.0"
        // The kit's sign-in module needs it to build. Cefit signs in nowhere: it only uses its encrypted store (see the manifest).
        // The server that passes sealed data between devices, and the word it asks for; in local.properties, not in git.
        val local = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
        listOf("SYNC_URL", "SYNC_APP_KEY").forEach { buildConfigField("String", it, "\"${local.getProperty(it, "")}\"") }
        manifestPlaceholders["appAuthRedirectScheme"] = "com.cefit.app.none"
    }

    // Own signing key: keystore/keystore.properties (never in git; copy in Drive: Ce Apps/Común).
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore/keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // Debug uses the release key too when there is one, so a test build and a published one update each other.
        debug {
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The translator brings big native libraries: compressed in the APK, the download is half.
    packaging { jniLibs.useLegacyPackaging = true }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // The tests of the screens are slow one after the other: three classes at a time.
        unitTests.all { it.maxParallelForks = 3; it.maxHeapSize = "1500m" }
    }

    androidResources {
        generateLocaleConfig = true
    }
}

dependencies {
    implementation(project(":kit"))
    implementation(project(":kitshare"))
    implementation(project(":kitauth"))
    implementation(kitLibs.androidx.biometric)
    implementation(kitLibs.glance.appwidget)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.health.connect)
    // Recipes in another language, translated on the phone itself.
    implementation(libs.mlkit.translate)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.test.manifest)
    testImplementation(libs.okhttp.mockwebserver)
}
