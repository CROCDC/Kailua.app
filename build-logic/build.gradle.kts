plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.gradle.android)
    implementation(libs.gradle.kotlin)
    implementation(libs.gradle.kotlin.compose)
    implementation(libs.gradle.kover)
    implementation(libs.gradle.ksp)
    implementation(libs.gradle.hilt)
    implementation(libs.gradle.room)
}
