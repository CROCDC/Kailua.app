# Kailua

App Android para el velero Kailua: instrumentos, salidas, rendimiento y ETA a partir del
NMEA 0183 que reparte el gateway WiFi de a bordo. Solo escucha: nunca le escribe al gateway.

## Estado

| Etapa | Qué trae | |
|---|---|---|
| 1. Base | Conexión, estado del barco, simulador, registro descargable, actualización | hecha |
| 2. Instrumentos | Rosa de viento y números grandes | |
| 3. Panel flotante | Encima de Navionics | |
| 4. Salidas | Grabación, eventos, resumen, exportar | |
| 5. Rendimiento | Tramos estables, polar propia, prueba de ajuste | |
| 6. ETA | Lugares, llegada y planificación | |

Qué probar en el barco: [docs/prueba-a-bordo.md](docs/prueba-a-bordo.md).

## Módulos

| Módulo | Qué es |
|---|---|
| `core:nmea` | Parser y escritor NMEA 0183. Kotlin puro |
| `core:domain` | Viento real, ángulos, vencimiento de datos, chequeo del anemómetro, simulador. Kotlin puro |
| `core:data` | Fuentes (TCP, reproducción, simulador), estado del barco, registros, ajustes, actualización |
| `core:ui` | Tema, formatos y componentes compartidos |
| `core:testing` | Gateway falso para los tests |
| `feature:*` | Una pantalla cada uno: `status`, `logs`, `settings` |
| `app` | Navegación, servicio y armado |
| `build-logic` | Plugins de convención de Gradle |

Todo lo que se sabe del barco está en `BoatRepository.session`. Ningún otro módulo abre sockets
ni interpreta frases. Un dato vencido no existe en ese estado, así que no se puede mostrar.

Sumar un módulo: crear `feature/x` con el plugin `kailua.feature`, incluirlo en
`settings.gradle.kts` y agregarlo a `Destination` en `Home.kt`.

## Compilar

JDK 21 y SDK de Android (`sdk.dir` en `local.properties` o `ANDROID_HOME`).

```
./gradlew :app:assembleRelease               # APK
./gradlew test koverLog koverVerify          # tests, con piso de cobertura del 90 %
./gradlew :app:connectedDebugAndroidTest     # necesita un equipo o emulador
```

## Publicar

Cada push a `main` que pasa los tests deja `kailua-<build>.apk` en la publicación `ultima`. La
app la compara con la suya en **Ajustes** y ofrece descargarla. Las demás ramas solo dejan el
APK como artefacto del workflow.

`app/kailua.keystore` está en el repo para que toda máquina firme igual y se pueda instalar una
versión sobre otra. La firma, entonces, no prueba quién hizo el APK: bajarlo solo de acá.
