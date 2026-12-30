import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/** Módulo de Kotlin puro: sin Android. */
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    "testImplementation"(lib("junit"))
}
