/** Un Navionics falso para el emulador: el mismo paquete y los mismos nombres de vista. No va en la app. */
plugins {
    id("com.android.application")
}

android {
    namespace = "it.navionics.singleAppMarineLakesHD" // de acá sale el nombre completo de cada vista
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "it.navionics.singleAppMarineLakesHD"
        minSdk = 29
        targetSdk = 36
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
