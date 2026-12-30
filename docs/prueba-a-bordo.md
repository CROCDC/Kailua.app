# Prueba a bordo: etapas 1 a 3

Unos 30 minutos, con los instrumentos encendidos y la tablet en la WiFi del KC-2W. Si Android
avisa que esa red no tiene internet, elegir seguir conectado.

## 1. Datos

Abrir Kailua. Se conecta sola: arriba tiene que decir «Conectado al gateway · Grabando». El detalle
está en **Estado**.

- La posición, el SOG y el COG coinciden con los de Navionics.
- El viento aparente coincide con lo que se ve en el tope del palo, incluida la banda.
- El recuadro **Anemómetro** dice «Funciona» cuando hubo viento y cambió de dirección. «Sin
  viento» es que llegan los otros equipos y éste no: la WiFi equivocada, o el cable.
- Anotar el **paso del GPS** y las frases por segundo de «Qué llega».
- Navegando: el viento real estimado tiene sentido, y casi no cambia al virar.

Que funcione no quiere decir que esté calibrado ni alineado con la proa. Lo segundo se corrige en
Ajustes: motoreando derecho contra el viento, el ángulo tiene que dar 0°.

## 2. Cortes

- Apagar y prender la WiFi de la tablet: los datos pasan a `--` en 6 segundos y vuelven solos.
- Salir de la app, apagar la pantalla 15 minutos y volver. En **Registro**, el archivo que se
  estaba grabando no tiene que tener un hueco: comparar la hora de las líneas.

## 3. Dos clientes a la vez

Si el gateway acepta a Navionics y a Kailua juntos. Hay que probar los dos órdenes, 2 minutos cada
uno: Kailua primero y Navionics después, y al revés (con **Desconectar** y **Conectar**).

| Lo que se ve | Qué significa |
|---|---|
| Las mismas frases por segundo, «Sin cortes», y Navionics con datos | Acepta dos |
| «conexión rechazada» o «el gateway no contesta» | Acepta uno solo |
| «la cerró el gateway» al abrir Navionics | El último que entra echa al anterior |
| «conectado pero sin datos», o Navionics se queda sin datos | Acepta dos, pero le habla a uno |
| Cerca de la mitad de las frases | Las reparte entre los dos |

## 4. Registro

Se graba solo desde que se abre la app hasta que se toca **Desconectar**. En cada conexión quedan dos
archivos en **Registro**; con **Descargar** pasan a Descargas de la tablet:

- `datos-….csv`: un renglón por segundo con posición, SOG, COG y viento. Se abre con cualquier
  planilla. Una celda vacía es que en ese segundo el dato no era válido.
- `nmea-….txt`: todo lo que mandó el gateway. El de una navegación con viento sirve para probar en
  tierra todo lo que sigue.

## 5. Instrumentos

En **Viento**, a pleno sol y desde donde se timonea:

- Se leen de lejos el viento aparente y el SOG, y lo de abajo alcanza de cerca.
- La flecha llena entra por la banda de la que sopla. La marca hueca sobre el aro es el viento real
  estimado: ciñendo queda más abierta que la flecha.
- La pantalla sube sola al brillo máximo. Se apaga en **Ajustes** si calienta o gasta demasiado.
- Tablet parada, acostada y con la pantalla dividida con Navionics: no se corta nada.
- De noche, con el tema nocturno: no encandila. La banda de babor es la línea llena; la de estribor,
  la punteada.
- La pantalla no se apaga sola mientras está a la vista.

## 6. Panel sobre Navionics

La primera vez, en **Panel**, **Dar el permiso**. Después aparece solo al salir de Kailua.

- Con Navionics adelante, los números siguen vivos y se leen al sol. Elegir ahí el tamaño.
- Se arrastra con el dedo, y tocar y mover la carta fuera del panel anda como siempre.
- Al girar la tablet no queda fuera de la pantalla, y vuelve al lugar elegido para cada posición.
- La rayita de arriba lo minimiza. Un doble toque abre Kailua.
- El brillo se mantiene al máximo con Navionics adelante. Es lo que más depende del equipo.
- Si a la hora desaparece, buscar en los ajustes de batería del equipo y sacarle la restricción a
  Kailua.
