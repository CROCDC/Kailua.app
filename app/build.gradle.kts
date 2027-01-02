plugins {
    id("com.android.application")
    id("kailua.compose")
    id("kailua.hilt")
    id("kailua.coverage")
}

android {
    namespace = "app.kailua"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.kailua"
        minSdk = 29 // desde acá se guarda en Descargas sin pedir permisos
        // No subir a 37 sin pedir ACCESS_LOCAL_NETWORK: desde ahí Android bloquea el TCP a la
        // red local, que es donde está el gateway.
        targetSdk = 36
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 1
        versionName = "0.19.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GIT_SHA", "\"${providers.gradleProperty("gitSha").orNull?.take(7) ?: "local"}\"")
    }

    // Una sola clave, en el repo: sin ella cada máquina firma distinto y Android no deja
    // instalar una versión encima de la otra.
    val shared = signingConfigs.getByName("debug") {
        storeFile = file("kailua.keystore")
        storePassword = "kailua-app"
        keyAlias = "kailua"
        keyPassword = "kailua-app"
    }
    // Con -PreleaseApi las pruebas de CI actualizan contra un GitHub falso, por http. La de
    // desarrollo no se actualiza: la publicada le pasaría por encima.
    val fakeApi = providers.gradleProperty("releaseApi").orNull
    // Primero el archivo: la API contesta 60 veces por hora a cada dirección de internet, y en datos
    // móviles esa dirección la comparte mucha gente.
    val github = listOf(
        "https://github.com/CROCDC/Kailua.app/releases/download/ultima/ultima.json",
        "https://api.github.com/repos/CROCDC/Kailua.app/releases/tags/ultima",
    )
    fun addresses(all: List<String>) = all.joinToString(prefix = "{", postfix = "}") { "\"$it\"" }
    buildTypes.getByName("release") {
        signingConfig = shared
        buildConfigField("String[]", "RELEASE_ADDRESSES", addresses(fakeApi?.let(::listOf) ?: github))
        manifestPlaceholders["cleartext"] = (fakeApi != null).toString()
    }
    buildTypes.getByName("debug") {
        buildConfigField("String[]", "RELEASE_ADDRESSES", addresses(emptyList()))
        manifestPlaceholders["cleartext"] = "false"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures.buildConfig = true
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":core:ui"))
    implementation(project(":feature:instruments"))
    implementation(project(":feature:navionics"))
    implementation(project(":feature:panel"))
    implementation(project(":feature:status"))
    implementation(project(":feature:logs"))
    implementation(project(":feature:river"))
    implementation(project(":feature:forecasts"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:trips"))
    implementation(project(":feature:update"))
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.runtime.compose)

    testImplementation(project(":core:testing"))
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    kspTest(libs.hilt.compiler)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.uiautomator)
}
