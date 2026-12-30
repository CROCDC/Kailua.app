/** Un módulo de la app: pantalla y ViewModel sobre el estado del barco. */
plugins {
    id("kailua.android.library")
    id("kailua.compose")
    id("kailua.hilt")
}

dependencies {
    "implementation"(project(":core:domain"))
    "implementation"(project(":core:data"))
    "implementation"(project(":core:ui"))
    "implementation"(lib("hilt-lifecycle-viewmodel-compose"))
    "implementation"(lib("lifecycle-runtime-compose"))
    "testImplementation"(project(":core:testing"))
}
