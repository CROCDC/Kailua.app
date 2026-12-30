/** Ayudas para los tests de los demás módulos. No va en la app. */
plugins {
    id("kailua.jvm")
}

dependencies {
    api(project(":core:domain"))
}
