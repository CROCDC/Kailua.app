plugins {
    id("kailua.android.library")
    id("kailua.hilt")
}

dependencies {
    api(project(":core:domain"))
    api(libs.coroutines.core)
    implementation(libs.coroutines.android)
    implementation(libs.datastore)
    testImplementation(project(":core:testing"))
    testImplementation(libs.mockwebserver)
}
