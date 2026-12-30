/** Piso de cobertura del 90 %, en cada módulo que lo aplica y en la raíz para el total. */
plugins {
    id("org.jetbrains.kotlinx.kover")
}

kover {
    reports {
        filters {
            excludes {
                // Código generado: Hilt, Compose y BuildConfig.
                classes("*.BuildConfig", "*ComposableSingletons*", "*_Factory*", "*_HiltModules*", "*_MembersInjector", "*Hilt_*", "*_GeneratedInjector", "*_Impl*", "*.Dagger*", "hilt_aggregated_deps.*", "dagger.hilt.*", "*Module_*Factory*", "*HiltWrapper_*")
            }
        }
        verify {
            rule("Cobertura mínima de líneas") { minBound(90) }
        }
    }
}
