/** Una pantalla y su ViewModel. Conoce el dominio, no los datos: eso lo une `app`. */
plugins {
    id("kailua.android.library")
    id("kailua.compose")
    id("kailua.hilt")
    id("kailua.coverage")
}

dependencies {
    "implementation"(project(":core:domain"))
    "implementation"(project(":core:ui"))
    "implementation"(lib("hilt-lifecycle-viewmodel-compose"))
    "implementation"(lib("lifecycle-runtime-compose"))
    "testImplementation"(project(":core:testing"))
}
