plugins {
    id("org.jetbrains.kotlin.plugin.compose")
}

dependencies {
    "implementation"(platform(lib("compose-bom")))
    "implementation"(lib("compose-material3"))
    "testImplementation"(platform(lib("compose-bom")))
    "testImplementation"(lib("compose-ui-test-junit4"))
    "debugImplementation"(lib("compose-ui-test-manifest"))
}
