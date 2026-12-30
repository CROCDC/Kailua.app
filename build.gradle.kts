plugins {
    id("kailua.coverage")
}

dependencies {
    // core:testing son ayudas para los tests: no se mide.
    subprojects.filter { it.buildFile.exists() && it.path != ":core:testing" }.forEach { kover(it) }
}
