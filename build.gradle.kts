plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kover)
}

dependencies {
    kover(project(":core:nmea"))
    kover(project(":sonda"))
}

kover {
    reports {
        filters {
            excludes.classes("*.BuildConfig", "*ComposableSingletons*")
        }
        verify {
            rule("Cobertura mínima de líneas") { minBound(90) }
        }
    }
}
