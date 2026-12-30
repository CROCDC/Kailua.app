plugins {
    id("kailua.jvm")
    id("kailua.coverage")
}

dependencies {
    api(project(":core:nmea"))
    api(libs.coroutines.core)
    implementation(libs.javax.inject)
    testImplementation(project(":core:testing"))
    testImplementation(libs.coroutines.test)
}
