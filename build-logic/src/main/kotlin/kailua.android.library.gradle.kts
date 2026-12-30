plugins {
    id("com.android.library")
    id("org.jetbrains.kotlinx.kover")
}

android {
    namespace = "app.kailua" + path.replace(":", ".")
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig.minSdk = 29
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        targetSdk = 36
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    "testImplementation"(lib("junit"))
    "testImplementation"(lib("robolectric"))
    "testImplementation"(lib("androidx-test-core"))
    "testImplementation"(lib("coroutines-test"))
}
