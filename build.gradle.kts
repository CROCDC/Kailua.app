plugins {
    id("kailua.coverage")
}

dependencies {
    // core:testing son ayudas para los tests, y ci:navionics una app falsa para el emulador: no se miden.
    subprojects.filter { it.buildFile.exists() && it.path !in setOf(":core:testing", ":ci:navionics") }.forEach { kover(it) }
}
