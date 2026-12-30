/** Cobertura de todos los módulos juntos, con piso del 90 %. */
plugins {
    id("org.jetbrains.kotlinx.kover")
}

dependencies {
    subprojects.filter { it.buildFile.exists() }.forEach { "kover"(it) }
}

kover {
    reports {
        filters {
            excludes {
                // Código generado: Hilt, Compose y BuildConfig.
                classes("*.BuildConfig", "*ComposableSingletons*", "*_Factory*", "*_HiltModules*", "*_MembersInjector", "*Hilt_*", "*_GeneratedInjector", "*_Impl*", "*.Dagger*", "hilt_aggregated_deps.*", "dagger.hilt.*", "*_ProvideFactory*", "*_Provide*Factory*")
            }
        }
        verify {
            rule("Cobertura mínima de líneas") { minBound(90) }
        }
    }
}
