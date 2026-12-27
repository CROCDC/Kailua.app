# Kailua

App Android para el velero Kailua: instrumentos, salidas, rendimiento y ETA a partir del
NMEA 0183 que reparte el gateway WiFi de a bordo.

## Estado

Etapa 0: la **sonda**, un APK mínimo para responder a bordo las dos preguntas que cambian el
diseño, antes de construir la app. Cómo correrla: [docs/prueba-a-bordo.md](docs/prueba-a-bordo.md).

| Módulo | Qué es |
|---|---|
| `core:nmea` | Parser NMEA 0183 en Kotlin puro. Queda en la app definitiva. |
| `sonda` | La app de prueba. Se borra cuando la etapa 0 esté resuelta. |

## Compilar

JDK 21 y SDK de Android (`sdk.dir` en `local.properties` o `ANDROID_HOME`).

```
./gradlew :sonda:assembleDebug          # APK
./gradlew test koverLog koverVerify     # tests JVM + Robolectric, con piso de cobertura del 90 %
./gradlew connectedDebugAndroidTest     # panel sobre otra app; necesita un equipo o emulador
```

`sonda/sonda-debug.keystore` está en el repo a propósito: es la firma fija de un APK de prueba
que se instala a mano, para poder instalar una versión sobre la otra.
