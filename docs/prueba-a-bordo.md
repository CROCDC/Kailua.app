# Prueba a bordo

Dos preguntas: si el gateway acepta a Navionics y a la app a la vez, y si el panel flotante se
puede usar encima de Navionics. Unos 15 minutos, con los instrumentos encendidos.

## ¿Anda el anemómetro?

No hace falta nada de lo que sigue: conectar la tablet a la WiFi del KC-2W, abrir la app y tocar
**Empezar**. El recuadro «Anemómetro» lo dice en grande. La app solo escucha: no le manda nada al
equipo.

| Dice | Qué significa |
|---|---|
| **Funciona** | Llega el viento, midió velocidad y cambió la dirección |
| **Mide la velocidad** | Falta ver que cambie la dirección; con viento firme puede tardar |
| **Conectado, marca 0** | Hay señal; hace falta algo de viento para confirmar que mide |
| **Dato no válido** | El anemómetro manda viento, pero avisa que no sirve |
| **Falta el viento** | Llegan temperatura o humedad, pero no viento |
| **No hay señal** | Llegan otros equipos y el anemómetro no: cable, o la WiFi equivocada |
| **No llega nada** | Conectado al gateway, pero sin datos de ningún equipo |

Confirma que mide y que los datos llegan. No dice si está calibrado ni si quedó alineado con la proa.

## Preparar

1. Instalar el APK y abrirlo. Tocar **Dar el permiso** y habilitar «Mostrar sobre otras apps».
   Tiene que estar dado **antes** de empezar.
2. Conectar la tablet a la WiFi del KC-2W. Si Android avisa que no tiene internet, elegir
   seguir conectado.
3. Cerrar Navionics del todo (Forzar detención), para que la fase 1 mida a la sonda sola.

## 1. Dos clientes a la vez

Cada fase dura unos 2 minutos. «Nueva fase» también está en el panel.

| Fase | Qué hacer |
|---|---|
| 1 | **Empezar**, con Navionics cerrado |
| 2 | Tocar **Nueva fase**, abrir Navionics y esperar a que muestre posición y AIS |
| 3 | Tocar **Nueva fase** y forzar la detención de Navionics |

Después **Terminar** y **Compartir**. Falta el orden inverso:

4. Abrir Navionics, esperar a que reciba datos y recién ahí tocar **Empezar** en la sonda.
   Dejarla 2 minutos, **Terminar** y **Compartir** de nuevo.

En las fases con los dos conectados, mirar que **Navionics también siga recibiendo**: la sonda
solo sabe de sí misma.

| Lo que se ve | Qué significa |
|---|---|
| Fase 2 con las mismas frases por segundo que la 1, sin cortes, y Navionics con datos | Acepta dos clientes |
| «conexión rechazada» o «el gateway no contesta» con Navionics abierto | Acepta uno solo |
| «la cerró el gateway» o «conexión cortada» al abrir Navionics | El último que entra echa al anterior |
| «conectado pero sin datos», o Navionics se queda sin datos | Acepta dos, pero le habla a uno |
| Fase 2 con cerca de la mitad de las frases, sin cortes | Reparte las frases entre los dos |

Con el anemómetro desconectado es normal que no haya `MWV` y que aparezca el aviso «Sin viento».

## 2. Panel encima de Navionics

Con la sonda en marcha y Navionics adelante. Una app puede pedirle a Android que oculte los
paneles ajenos: si el panel desaparece al abrir Navionics y vuelve al salir, es eso. Los Ajustes
de Android lo hacen, así que ahí es normal que no se vea.

- [ ] El panel se ve sobre la carta, y también sobre los menús de Navionics
- [ ] Los números siguen cambiando después de 5 minutos
- [ ] Se arrastra sin temblar y no se sale de la pantalla
- [ ] **Minimizar** lo deja en un botón, y tocar ese botón lo trae de vuelta
- [ ] Doble toque abre la sonda
- [ ] Fuera del panel la carta se mueve y se amplía normal, incluso pegado al borde
- [ ] Los botones de Navionics responden con el panel a la vista
- [ ] Al girar la tablet el panel sigue visible
- [ ] En pantalla dividida se sigue viendo
- [ ] La pantalla no se apaga sola

## Qué mandar

Los dos informes que salen de **Compartir** (traen un resumen y el NMEA crudo) y lo que no haya
dado bien de la lista de arriba.
