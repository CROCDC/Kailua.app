plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
}

android {
    namespace = "app.kailua.sonda"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.kailua.sonda"
        minSdk = 26
        // No subir a 37 sin pedir ACCESS_LOCAL_NETWORK: desde ahí Android bloquea el TCP a la
        // red local, que es donde está el gateway.
        targetSdk = 36
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GIT_SHA", "\"${providers.gradleProperty("gitSha").orNull?.take(7) ?: "local"}\"")
    }

    // Clave fija y a la vista: identifica un APK de prueba que se instala a mano. Sin ella,
    // cada máquina firma distinto y Android no deja instalar una versión sobre otra.
    signingConfigs.getByName("debug") {
        storeFile = file("sonda-debug.keystore")
        storePassword = "sonda-debug"
        keyAlias = "sonda"
        keyPassword = "sonda-debug"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:nmea"))
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.coroutines.android)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.savedstate)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.uiautomator)
}
