# Kailua

App Android para el velero Kailua: instrumentos, salidas, rendimiento y ETA a partir del
NMEA 0183 que reparte el gateway WiFi de a bordo. Solo escucha: nunca le escribe al gateway.

## Estado

| Etapa | Qué trae | |
|---|---|---|
| 1. Base | Conexión, estado del barco, simulador, registro descargable, actualización | hecha |
| 2. Instrumentos | Rosa de viento y números grandes | hecha |
| 3. Panel flotante | Encima de Navionics | hecha |
| 4. Salidas | Grabación, eventos, resumen, exportar | hecha |
| 5. Rendimiento | Tramos estables, polar propia, prueba de ajuste | |
| 6. Derrotas | Cargar un GPX y arrancarlo con la salida. El viento y la corriente que vienen en cada parte. Falta: los avisos | en curso |
| 7. Río | Marea y viento de la costa, de internet y guardados | hecha |

Qué probar en el barco: [docs/prueba-a-bordo.md](docs/prueba-a-bordo.md).

## Arquitectura

Las dependencias apuntan siempre al dominio. Las pantallas no conocen los datos: `app` une cada
contrato con su implementación, con Hilt.

```
feature:*  ──►  core:domain  ◄──  core:data
    └──►  core:ui  ──►┘             ▲
                  app  ─────────────┘  (une todo)
```

| Módulo | Qué es |
|---|---|
| `core:nmea` | Parser y escritor NMEA 0183. Kotlin puro |
| `core:domain` | Estado del barco, cálculos, contratos de los repositorios y casos de uso. Kotlin puro |
| `core:data` | Implementa los contratos: gateway, reproducción, simulador, registros, ajustes, GitHub |
| `core:ui` | Tema, formatos y componentes compartidos |
| `core:testing` | Gateway y repositorios falsos para los tests |
| `feature:*` | Una pantalla cada uno, con su ViewModel |
| `app` | Navegación, servicio y armado |
| `build-logic` | Plugins de convención de Gradle |

Todo lo que se sabe del barco está en `BoatSource.session`. Ningún otro módulo abre sockets ni
interpreta frases. Un dato vencido no existe en ese estado, así que no se puede mostrar.

Con datos del barco se graban siempre dos archivos por conexión, sin que haya que pedirlo:
`datos-….csv`, un renglón por segundo con posición, velocidad, rumbo y viento, y `nmea-….txt`, todo
lo que mandó el gateway. El NMEA de conexiones anteriores se comprime solo (`.txt.gz`). Lo simulado y
lo reproducido no se graba.

Lo que le pasa a la app va aparte, en `AppLog`: cortes de WiFi y del gateway, memoria, errores con su
detalle y por qué Android la cerró la vez anterior. Se ve y se comparte en **Barco → App**. Un
error que se atrapa y no se muestra en pantalla se anota ahí.

Una salida guarda en Room, cada segundo, lo que midieron los equipos, y con su hora lo que se marcó:
velas, motor (el interno o el fuera de borda) y notas. Solo a vela, sin ningún motor, cuenta para lo que
rinde el barco. El viento real, las distancias y los tramos estables se calculan siempre de ahí,
así que corregir un cálculo corrige también las salidas viejas. Un rato sin datos queda como hueco: no
se inventa. Las del simulador se marcan y no cuentan.

Las amarras se aprenden de las salidas: son los lugares donde el barco estaba quieto al empezar o al
terminar. De una conocida, la salida empieza sola al alejarse más de media milla e incluye lo navegado
desde que se soltó; termina sola a los diez minutos de volver y quedarse quieto. De un lugar que no
conoce, pregunta. No hay ninguna posición escrita en el código.

Cada salida empieza con las velas de siempre, elegidas en Ajustes, y se cambian navegando con un toque. Si se
marcaron mal, se corrigen después desde el detalle.

El aviso fijo del servicio (`BoatNotification`) muestra los datos del barco con cualquier app y con la
pantalla bloqueada. Un dato vencido tampoco se muestra ahí. No usa recursos de la app: lo dibuja Android en otro
proceso, que recién actualizada puede tener los de la versión anterior, y si no los encuentra la cierra.

Del AIS solo se mira si anda, en Barco: cuántos barcos escuchó y cuántas veces emitió. Un `VDO` cuenta
como emisión si trae canal de radio; sin canal es solo la posición que el equipo informa por el cable.
Cada salida guarda dónde y cuándo emitió, y cuántos barcos se escuchaban.

Los crashes quedan en el registro de la app, y además se copian a Descargas: si se cae apenas abre no se
llega a esa pantalla.

Una **derrota** es por dónde se piensa ir, de punto a punto. Se arma en Navionics, con la carta a la vista, y acá se carga su
GPX: lo que Navionics ya hace (trazarla, la distancia, el desvío) no se repite. Arrancarla empieza también la salida, y
dura lo que ella: por eso cuál se sigue está guardado en la salida (`trips.routeId`). De un GPX van las rutas; si no trae,
las trazas, con los puntos donde doblan. Puntos sueltos, un punto sin posición o un archivo cortado no cargan nada: con un
punto menos sería otra derrota.

Lo que viene (`RouteOutlook`) es el viento de cada hora en el lugar donde se va a estar a esa hora, y su ángulo con el tramo.
Cuánto se avanza sale de la última media hora sobre la derrota (`RouteWatch`); hasta tener diez minutos, y antes de salir, de
una velocidad puesta a mano, con bordos a 45° donde el viento entre más cerrado: no hay una polar propia todavía. El
pronóstico es el promedio de ECMWF, GFS e ICON, siempre de puntos en el agua, y si no coinciden lo dice. A Open-Meteo se le mandan los lugares de la
derrota redondeados a un kilómetro. Se baja cada media hora y queda guardado con la derrota.

La **corriente** (`RouteCurrents`) sale de un modelo de 8 km, también por Open-Meteo, que avisa que no sirve para navegar cerca de
la costa. Contra seis semanas de mareógrafos erra hasta hora y media en cuándo se da vuelta: si en ese rato cambia de lado, la app
dice que está cambiando. Cerca de San Isidro el modelo no tiene agua que se mueva; ahí, y sin internet, va por la marea
de Río: en creciente río arriba, en bajante río abajo, sin decir cuántos nudos. Todo eso se mide con
`tools/corrientes/comparar.py`.

Cada versión nueva de la base necesita su migración y su test: los esquemas están en
`core/data/schemas`.

Además de la actualización, usan internet **Río**, solo con esa pantalla a la vista, y las **derrotas**, mientras se mira o se
sigue una. La marea de la
luna se calcula en el equipo (`Harmonics`), así que anda siempre; el viento la mueve más de medio metro, y por eso se
corrige con lo último medido y con el pronóstico del INA (`TideOutlook`). Lo bajado queda guardado y cada dato dice de
cuándo es. A bordo la WiFi del gateway no tiene internet: esas descargas piden los datos móviles, y lo del barco sigue
por la WiFi.

| Qué | De dónde | Ojo |
|---|---|---|
| Altura y pronóstico del río | [INA](https://alerta.ina.gob.ar/a5), API pública sin clave | No publica condiciones de uso. Parte de lo que retransmite es del SHN |
| Viento medido | METAR de los aeropuertos, por la [NOAA](https://aviationweather.gov/data/api/) | Uno por hora |
| Pronóstico de viento | [Open-Meteo](https://open-meteo.com/en/terms), CC BY 4.0 | Gratis solo para uso no comercial |

Del SHN no se baja nada: su aviso legal prohíbe usar sus datos en aplicaciones. Solo hay un enlace a sus avisos. Las
constantes de la marea las genera `tools/mareas/ajuste.py` con los históricos públicos de la CARP y del INA, y ahí mismo
se mide cuánto erran.

El panel flotante corre en el mismo servicio que graba. Muestra lo fijo más los `Indicator` que
publica cada módulo con Hilt: no conoce a ninguno.

Un caso de uso existe si tiene algo que decidir o coordinar; si no, el ViewModel usa el contrato.

Sumar un módulo: crear `feature/x` con el plugin `kailua.feature`, incluirlo en
`settings.gradle.kts` y agregarlo a `Destination` en `Home.kt`. Si tiene un dato para el
panel, publicarlo como en `InstrumentsIndicators`.

## Diseño

Se usa a pleno sol y con el barco moviéndose. De ahí salen las reglas, que viven en `core:ui`:

- **Cinco secciones.** Navegar (los instrumentos y lo de la salida en curso), Río (el agua y el viento de un lugar), Salidas (las navegadas y las derrotas), Barco (los
  equipos, los registros y lo que le pasó a la app) y Ajustes. La barra va abajo con la pantalla
  parada y al costado acostada. Arriba, en todas, la conexión y la grabación: si algo anda mal se
  pone amarilla, y tocarla lleva a Barco.
- **Cada color dice una sola cosa.** Tinta casi negra sobre blanco para los datos; azul lo que se
  toca o está elegido; rojo y verde, solo babor y estribor; amarillo, un problema. Lo que anda bien
  no lleva color. `SIMULADO` va rayado como cinta de obra. De noche todo es rojo sobre negro, y
  babor va lleno y estribor hueco.
- **El aro del viento** (`WindDial`) se llena desde la proa hasta el viento aparente, con el color de
  la banda. La flecha del aparente va sobre el aro y la marca del real por dentro: nunca se tapan.
  Es el mismo en la app y en el panel flotante.
- **Los números** van en Barlow angosta, con cifras del mismo ancho, tan grandes como entren
  (`LargeReading`). Un dato viejo se atenúa y dice hace cuánto no llega; a los 6 s es `--`. Lo
  estimado lleva la marca `est.`.
- **Lo que se toca navegando mide 60 dp o más**, y se resuelve con un toque: `BigButton`,
  `Segmented`. Nada de listas desplegables. En el teléfono las velas van en una hoja que se abre
  desde la tira de la salida; en la tablet están siempre a la vista.
- **Nada por debajo de 15 sp.**

La letra es [Barlow](https://github.com/jpt/barlow) (SIL OFL) y los íconos son de
[Lucide](https://lucide.dev) (ISC), pasados a código en `Icons.kt`. Las licencias están en
`core/ui/licenses`.

## Compilar

JDK 21 y SDK de Android (`sdk.dir` en `local.properties` o `ANDROID_HOME`).

```
./gradlew :app:assembleRelease               # APK
./gradlew test koverLog koverVerify          # tests, con piso del 90 % en cada módulo
./gradlew :app:connectedDebugAndroidTest     # necesita un equipo o emulador
```

En CI, además, corren sobre el APK que se publica, en Android 13, 15 y 16, contra un gateway falso:

- `ci/resistencia.py`: una navegación con otra app adelante, la pantalla apagada y Android en su
  ahorro más agresivo; después un corte del gateway, uno de la WiFi, y la app muerta. Compara lo
  que se mandó con lo que se grabó, y que la salida empezada al principio siga entera. La
  pantalla queda apagada 3 minutos.
- `ci/actualizacion.py`: la app se actualiza a sí misma, también desde la versión publicada, y vuelve a abrirse.

La misma navegación con una hora de pantalla apagada no corre en CI, porque es muy larga. De vez
en cuando, a mano, con un solo emulador prendido (imagen *Google APIs*, no *Google Play*: necesita
`adb root`):

```
./gradlew :app:assembleRelease
python3 ci/resistencia.py app/build/outputs/apk/release/app-release.apk --minutes 60
```

## Publicar

Cada push a `main` que pasa los tests deja `kailua-<build>.apk` en la publicación `ultima`, donde
quedan los tres más nuevos. Al arrancar, la app la compara con la suya y ofrece actualizarse: baja el más
nuevo que haya en ese momento, aunque haya ofrecido otro, comprueba que llegó
entero y lo instala sola. Desde Android 12 no pregunta nada; antes, Android pide confirmar.
Conectada al barco espera, porque instalar la reinicia. Las demás ramas solo dejan el APK como
artefacto del workflow.

`app/kailua.keystore` está en el repo para que toda máquina firme igual y se pueda instalar una
versión sobre otra. La firma, entonces, no prueba quién hizo el APK: bajarlo solo de acá.
