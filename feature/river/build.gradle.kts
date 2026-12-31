plugins {
    id("kailua.feature")
}

dependencies {
    // El widget tiene una entrada que arma Hilt: se prueba con el armado de verdad.
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)
}
