plugins {
    id("kailua.android.library")
    id("kailua.hilt")
    id("kailua.coverage")
    id("androidx.room")
}

// El esquema de cada versión queda en el repositorio: contra él se prueban las migraciones.
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":core:domain"))
    api(libs.coroutines.core)
    implementation(libs.coroutines.android)
    implementation(libs.androidx.core)
    implementation(libs.datastore)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    testImplementation(project(":core:testing"))
    testImplementation(libs.mockwebserver)
}
