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
| 6. ETA | Lugares, llegada y planificación | |
| 7. Río | Marea y viento de la costa, de internet y guardados, y su widget para la pantalla de inicio | hecha |
| 8. Pronósticos | The forecast of each crossing, with its screenshots, saved to be read without signal | hecha |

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
| `feature:*` | Una pantalla cada uno, con su ViewModel. `feature:river` trae además el widget de la pantalla de inicio, y `feature:navionics`, el servicio que mira Navionics |
| `app` | Navegación, servicio y armado |
| `build-logic` | Plugins de convención de Gradle |

Todo lo que se sabe del barco está en `BoatSource.session`. Ningún otro módulo abre sockets ni
interpreta frases. Un dato vencido no existe en ese estado, así que no se puede mostrar.

Con datos del barco se graba siempre, sin que haya que pedirlo, y una sola grabación a la vez. Cada
una son dos archivos con la hora de inicio en el nombre: `datos-….csv`, un renglón por segundo con
posición, velocidad, rumbo y viento, y `nmea-….txt`, todo lo que mandó el gateway. En **Barco →
Registros** se ven como una sola, con la hora a la que empezó, y se descargan, se comparten y se
borran juntos. No hay botón de grabar ni forma de dejar de grabar: si dependiera de acordarse, un
olvido perdería el NMEA. Lo que se puede es terminar la que se está grabando, que empieza otra en el
acto sin perder una línea, y recién ahí borrarla. El NMEA de las terminadas se comprime solo
(`.txt.gz`). Lo simulado y lo reproducido no se graba.

Lo que le pasa a la app va aparte, en `AppLog`: cortes de WiFi y del gateway, memoria, errores con su
detalle y por qué Android la cerró la vez anterior. Se ve y se comparte en **Barco → App**. Un
error que se atrapa y no se muestra en pantalla se anota ahí.

Una salida guarda en Room, cada segundo, lo que midieron los equipos, y con su hora lo que se marcó:
velas (la mayor con sus rizos, y las de proa, que se enrollan, enteras o por cuartos, a ojo), motor (el interno o el fuera de borda, y a ojo su potencia) y notas. Solo a vela, sin ningún motor, cuenta para lo que
rinde el barco. El viento real, las distancias y los tramos estables se calculan siempre de ahí,
así que corregir un cálculo corrige también las salidas viejas. Un rato sin datos queda como hueco: no
se inventa. Las del simulador se marcan y no cuentan.

La salida empieza sola, sin preguntar, e incluye lo navegado desde que se soltó. Alcanza con lo primero de esto que pase
(`TripAdvisor`), y en el registro de la app queda anotado cuál fue:

- **En Navionics se activa una ruta o empieza un trazado**, aunque el barco esté quieto o Kailua no tenga conexión con él.
- **Se alejó más de media milla de una amarra conocida.** Se aprenden de las salidas: son los lugares donde el barco estaba
  quieto al empezar o al terminar. No hay ninguna posición escrita en el código.
- **Anda desde hace un minuto**, y no salió de una amarra conocida.

Un aviso cuenta que empezó y deja descartarla con un toque. Terminada o descartada una, no empieza otra hasta que el barco
se quede quieto cinco minutos o se vaya de la amarra, o hasta que en Navionics se apague el trazado y se prenda de nuevo: uno
olvidado no empieza otra. Termina sola a los diez minutos de volver y quedarse quieto. Lo
simulado no empieza ninguna.

Lo de Navionics lo mira `feature:navionics` con un servicio de accesibilidad, que se prende en los ajustes de Android. Android
le avisa solo lo que cambia en Navionics, y de ahí mira si están tres vistas, por su nombre interno: no lee textos, así que no
depende del idioma. Los nombres salen de la versión 24.5.1; si Navionics los cambia, las otras dos formas siguen andando.

- Una ruta que se está planificando no cuenta: la consola de navegación aparece recién al activarla.
- Con otra app adelante o la pantalla apagada vale lo último que se vio, durante una hora.
- En un teléfono acostado Navionics esconde la consola de la ruta: ahí se ve el trazado, pero no una ruta que se activó acostado.

Cuánto hay desenrollado de la vela de proa es parte de las velas puestas: cambiarlo es una maniobra más, con su hora, y cada
tramo estable es de un solo aparejo, así que lo que rinde el barco con el Génova 1 entero no se mezcla con lo que rinde al
50 %. Lo marcado antes de la 0.18 no dice cuánto iba enrollado, y se muestra entero.

Cada salida empieza con las velas de siempre, elegidas en Ajustes, y se cambian navegando con un toque.

Lo que se marcó mal o no se marcó se corrige después, desde el detalle: la salida se ve como una lista de cambios de
velas y de motor (`TripStage`), cada uno se toca para corregir qué fue y a qué hora, y los que faltan se agregan
eligiendo el momento sobre la velocidad. Una corrección (`TripCorrection`) solo cambia los toques, nunca lo que
midieron los equipos, y vale hasta el próximo cambio de lo mismo: las velas olvidadas al salir quedan izadas aunque
después se haya prendido y apagado el motor. Se guarda junto con el resumen rehecho, y se puede deshacer.

Una salida se lleva entera en un solo archivo, de dos maneras (`TripExport`):

- **PDF**, para mirarla (`TripPdf`). La primera hoja es todo dibujado: la traza, con el número de cada cambio y hacia dónde
  iba el viento, y debajo, con las mismas horas, la velocidad, el viento real y el aparente, de dónde venía, las velas y el
  motor con su potencia. En las otras va escrito: lo que pasó, los instrumentos cada tanto y los tramos estables.
- **Para una IA**, en texto simple (`TripText`). Primero dice qué es cada dato, en qué unidad y si se midió o se estimó, que
  los números solos no lo dicen; después, los mismos datos en tablas. El registro va de a intervalos, para que entre entero.

Los arma `feature:trips`, con los mismos textos que la pantalla, y `core:data` los pide por su contrato (`TripReport`) y los
deja en Descargas. El PDF lo escribe `Pdf`, sin el de Android: en los tests ese no existe, y así se prueba el archivo de
verdad, también que ningún texto pise a otro. Segundo por segundo, los datos están en los registros, en Barco.

El aviso fijo del servicio (`BoatNotification`) muestra los datos del barco con cualquier app y con la
pantalla bloqueada. Un dato vencido tampoco se muestra ahí. No usa recursos de la app: lo dibuja Android en otro
proceso, que recién actualizada puede tener los de la versión anterior, y si no los encuentra la cierra.

Del AIS solo se mira si anda, en Barco: cuántos barcos escuchó y cuántas veces emitió. Un `VDO` cuenta
como emisión si trae canal de radio; sin canal es solo la posición que el equipo informa por el cable.
Cada salida guarda dónde y cuándo emitió, y cuántos barcos se escuchaban.

Los crashes quedan en el registro de la app, y además se copian a Descargas: si se cae apenas abre no se
llega a esa pantalla.

Cada versión nueva de la base necesita su migración y su test: los esquemas están en
`core/data/schemas`.

**Río** es lo único, además de la actualización, que usa internet: con esa pantalla a la vista y, si el widget está
puesto, cada media hora. La marea de la luna se calcula en el equipo (`Harmonics`), así que anda siempre; el viento la
mueve más de medio metro, y por eso se corrige con lo último medido y con el pronóstico del INA (`TideOutlook`). Lo
bajado queda guardado y cada dato dice de cuándo es. A bordo la WiFi del gateway no tiene internet: esas descargas piden
los datos móviles, y lo del barco sigue por la WiFi.

La pantalla muestra un lugar por vez, y de él dos bloques con la misma forma, el agua y el viento. Cada uno lleva un solo
número grande con lo que hay ahora y su flecha, una frase con lo que hace, de dónde sale el dato, y lo que viene en una
tabla: las tres próximas pleamares y bajamares con su día, su hora, su altura y lo que puede errar cada una, como en una
tabla de mareas, y el viento y la racha cada tres horas. El gráfico va de seis horas atrás a un día adelante, y en su eje
dice cuál es ahora y dónde empieza mañana.

El **widget** de la pantalla de inicio (`RiverWidget`) es lo de arriba de cada bloque, para verlo sin abrir la app: el
lugar y la hora de la cuenta; el agua, con su flecha y la próxima vuelta; el viento, con su flecha y la racha. Si viene
una crecida o no hay mediciones, lo dice en un renglón amarillo. Muestra el lugar elegido en Río, con el tema de día o de
noche de la app, y tocarlo abre la app en Río. Se agrega desde la lista de widgets del equipo o con el botón que hay en
Río mientras no haya ninguno puesto.

- Android lo despierta cada media hora, que es lo más seguido que deja: se dibuja con lo guardado y, si lo nuevo se baja
  en unos segundos, otra vez. Mientras la app vive, lo que cambie en Río se ve también ahí.
- No se actualiza a cada minuto, así que la hora que muestra es la de la cuenta: un dato viejo se nota.
- No lleva la letra de la app: Android no deja usar una propia en un widget. Los colores sí son los del tema.

**Río → Pronósticos** has the forecast of each crossing as it was put together ashore: the wind of each source every three
hours, the notes and the screenshots. It opens on the next crossing and says when it was reviewed.

- `tools/pronosticos/subir.py` uploads it to Firestore from the computer, in a single write. How to call it is at the top of
  the script.
- The app downloads it with mobile data while it is in view, in any section, every ten minutes, and keeps it on the phone:
  the footer says whether everything is already saved. Without signal, what was saved stays.
- It reads Firestore through its REST API instead of Firebase's SDK, which would go out through the gateway's WiFi, and that
  one has no internet.
- This repo and the APK are public, and a forecast says where the boat is going to be. So it is stored under a key that is
  typed once in the app and is never in the code. `tools/pronosticos/firestore.rules` lets whoever has the key read, nobody
  list the keys, and nobody but the owner of the project write.
- Lo que falle ahí se anota en el registro de la app y nada más: no puede cerrar una app que está grabando.

| Qué | De dónde | Ojo |
|---|---|---|
| Altura y pronóstico del río | [INA](https://alerta.ina.gob.ar/a5), API pública sin clave | No publica condiciones de uso. Parte de lo que retransmite es del SHN |
| Viento medido | METAR de los aeropuertos, por la [NOAA](https://aviationweather.gov/data/api/) | Uno por hora |
| Pronóstico de viento | [Open-Meteo](https://open-meteo.com/en/terms), CC BY 4.0 | Gratis solo para uso no comercial |

Del SHN no se baja nada: su aviso legal prohíbe usar sus datos en aplicaciones. Solo hay un enlace a sus avisos. Las
constantes de la marea las genera `tools/mareas/ajuste.py` con los históricos públicos de la CARP y del INA, y ahí mismo
se mide cuánto erran.

Abierta, la app no deja de buscar el barco ni de grabar: no hay forma de quedarse sin grabar por olvido. Se apaga
a mano (`TurnOff`), desde el aviso fijo o desde Barco, y siempre pregunta antes. Apagada no corre el servicio, ni queda en
recientes, y no vuelve sola: ni al actualizarse. Abrirla la prende.

El panel flotante corre en el mismo servicio que graba. Muestra lo fijo más los `Indicator` que
publica cada módulo con Hilt: no conoce a ninguno.

Un caso de uso existe si tiene algo que decidir o coordinar; si no, el ViewModel usa el contrato.

Sumar un módulo: crear `feature/x` con el plugin `kailua.feature`, incluirlo en
`settings.gradle.kts` y agregarlo a `Destination` en `Home.kt`. Si tiene un dato para el
panel, publicarlo como en `InstrumentsIndicators`.

## Diseño

Se usa a pleno sol y con el barco moviéndose. De ahí salen las reglas, que viven en `core:ui`:

- **Cinco secciones.** Navegar (los instrumentos y lo de la salida en curso), Río (el agua y el viento de un lugar), Salidas, Barco (los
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
- `ci/navionics.py`: con un Navionics falso, del mismo paquete y los mismos nombres de vista, la salida empieza sola con una
  ruta activa o un trazado, y no con una ruta que se está planificando.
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
quedan los tres más nuevos. Al abrirse, la app la compara con la suya y, si es más nueva, la baja sin preguntar
ni avisar y comprueba que llegó entera. Si no hay internet, insiste. Lo único que pregunta es si se instala, con la
versión ya descargada y sin el barco conectado, porque instalar la reinicia. Con «Ahora no» queda descargada, y se
instala desde Ajustes o la próxima vez que se abra. La primera vez Android pide el permiso de instalar; antes de
Android 12, además, muestra siempre su propia confirmación. Las demás ramas solo dejan el APK como artefacto del
workflow.

Cuál es la última lo lee de `ultima.json`, un archivo publicado al lado de los APK. Si no está, se lo pregunta a la API
de GitHub, que sola no alcanza: contesta 60 veces por hora a cada dirección de internet, y en datos móviles esa
dirección la comparte mucha gente. Al pasarse da `HTTP 403`, y la app no se enteraba de la versión nueva.

`app/kailua.keystore` está en el repo para que toda máquina firme igual y se pueda instalar una
versión sobre otra. La firma, entonces, no prueba quién hizo el APK: bajarlo solo de acá.
