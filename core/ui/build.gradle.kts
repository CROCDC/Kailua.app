plugins {
    id("kailua.android.library")
    id("kailua.compose")
    id("kailua.coverage")
}

dependencies {
    api(project(":core:domain"))
    implementation(libs.activity.compose)
}
