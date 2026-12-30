# Prueba a bordo

Acá está solo lo que no se puede probar sin el barco: si los equipos de verdad se comportan como
los falsos de los tests, y si se lee desde el timón. Que grabe horas sin huecos, que sobreviva a los
cortes, que el panel siga vivo y que se actualice lo prueban los tests en cada cambio.

Unos 15 minutos, con los instrumentos encendidos y la tablet en la WiFi del KC-2W. Si Android avisa
que esa red no tiene internet, elegir seguir conectado.

La primera vez la app pide avisar, no tener límite de batería y, en **Ajustes → Panel flotante**, mostrarse sobre otras
apps. Hacen falta los tres.

## 1. Los datos son los del barco

- La posición, el SOG y el COG coinciden con los de Navionics.
- El viento aparente coincide con lo que se ve en el tope del palo, incluida la banda.
- En **Barco**, el anemómetro dice «Funciona» cuando hubo viento y cambió de dirección.
- Motoreando derecho contra el viento el ángulo da 0°. Si no, se corrige en **Ajustes → Alineación del anemómetro**.

## 2. Navionics y Kailua a la vez

Si el gateway acepta a los dos juntos. Probar los dos órdenes, 2 minutos cada uno: Kailua primero y
Navionics después, y al revés (con **Desconectar** y **Conectar**).

| Lo que se ve en Barco → Gateway | Qué significa |
|---|---|
| Las mismas frases por segundo, «Sin cortes», y Navionics con datos | Acepta dos |
| «conexión rechazada» o «el gateway no contesta» | Acepta uno solo |
| «la cerró el gateway» al abrir Navionics | El último que entra echa al anterior |
| «conectado pero sin datos», o Navionics se queda sin datos | Acepta dos, pero le habla a uno |
| Cerca de la mitad de las frases | Las reparte entre los dos |

## 3. Se lee

A pleno sol y desde donde se timonea, en la app y en el panel sobre Navionics. Si no alcanza, en
**Ajustes** está **Brillo al máximo de día**, y en **Ajustes → Panel flotante** el tamaño.

## Una derrota de Navionics

No hace falta estar a bordo: alcanza con el equipo que tenga Navionics.

- En Navionics, compartir una ruta como GPX y elegir **Kailua**. Tiene que abrirse en **Salidas → Derrotas** con la ruta cargada, y los
  mismos puntos y millas. Si Kailua no aparece para elegir, guardar el archivo y cargarlo con **Cargar un GPX**.
- **Ver el viento que viene**: las horas y los kn se parecen a los de Windguru para esos lugares.

Navegándola, con los datos móviles prendidos:

- La tira al pie de **Navegar** dice lo próximo que cambia, y a los diez minutos la velocidad ya es la de verdad.
- Los instrumentos no se cortan cuando baja el pronóstico, cada media hora.
- La corriente: con el mismo viento y las mismas velas, comparar el SOG a favor y en contra, o mirar una boya. Anotar la hora en que
  se da vuelta: es lo único que ningún test puede comprobar.

## Río, con la WiFi del barco

Con los datos móviles prendidos y la tablet o el teléfono en la WiFi del gateway:

- En **Río**, **Actualizar** trae la altura y el viento, y los instrumentos no se cortan mientras tanto.
- Al lado de la escala de San Fernando, la altura de **Ahora** coincide con lo que marca, con 10 o 20 cm de diferencia.
