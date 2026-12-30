# Informe de rendimiento

Las tablas las rellena `python loadtest/export.py` a partir de los informes de Gatling y de las métricas del servidor. Los datos completos están en [performance](performance): `resultados.json`, `resultados.csv` y las series por segundo de cada perfil.

## Cómo se ha medido

- **Un solo equipo:** la aplicación, PostgreSQL 17 embebido y el generador de carga comparten 12 núcleos con Windows 11. No hay red de por medio. En un servidor real las cifras cambiarán.
- **Datos:** 5.000 clientes, 8.000 expedientes, 24.000 tareas, 6.000 plazos, 5.000 citas, 40.000 actuaciones, 40.000 apuntes de horas, 4.000 documentos con 20.000 fragmentos y 4.000 facturas en un despacho.
- **Usuarios:** consultan, buscan, escriben actuaciones y preguntan al asistente, con pausas de 2 a 5 segundos.
- **Cuándo:** A, B, C, D y la comparativa de V5, el 28 de diciembre de 2026. E, F y G, el 29. Los perfiles A a F no se han repetido sobre el código final: qué cambió después y cómo se comprobó está en [Cambios posteriores](#cambios-posteriores-a-la-carga). E se repitió entera porque la primera vez se cortó al suspenderse el equipo a los 15 minutos; lo que midió hasta entonces está en [corte-28-12](performance/corte-28-12).
- **Cuentas compartidas:** de A a E, todos los usuarios virtuales usan tres cuentas. Por eso el límite por persona del asistente (20 consultas por minuto) salta con 100 usuarios o más; con una cuenta por persona no ocurriría. El límite general se subió de 600 a 6.000 peticiones por minuto y persona solo en este entorno.
- **Objetivos:** P95 inferior a 500 ms, P99 inferior a 1.500 ms y menos del 1 % de errores.

## Resultado de los perfiles

Tiempos en milisegundos.

<!-- tabla:resumen -->
| Perfil | Peticiones | Pet./s | Media | P50 | P95 | P99 | Máx. | Errores |
|---|---|---|---|---|---|---|---|---|
| A | 6.234 | 9,9 | 22 | 11 | 67 | 155 | 191 | 0 |
| B | 12.436 | 19,7 | 21 | 11 | 63 | 149 | 198 | 0 |
| C | 24.934 | 39,6 | 19 | 10 | 57 | 128 | 189 | 6 |
| D | 64.786 | 135,0 | 24 | 12 | 77 | 154 | 564 | 635 |
| E | 36.344 | 19,9 | 19 | 10 | 56 | 124 | 184 | 0 |
| F | 64.831 | 135,1 | 23 | 9 | 88 | 187 | 656 | 0 |
<!-- fin -->

Uso del servidor y respuestas:

<!-- tabla:servidor -->
| Perfil | CPU de la aplicación, media y máx. | CPU del equipo, media y máx. | Heap máx. (MB) | Conexiones máx. | En espera máx. | HTTP 200 | HTTP 429 | Otros | Tiempos agotados |
|---|---|---|---|---|---|---|---|---|---|
| A | 0,4 y 1,6 % | 7,2 y 30,9 % | 130 | 2 | 0 | 6.234 | 0 | 0 | 0 |
| B | 0,7 y 2,1 % | 11,3 y 36,1 % | 131 | 4 | 0 | 12.436 | 0 | 0 | 0 |
| C | 1,1 y 2,2 % | 15,8 y 41,6 % | 134 | 4 | 1 | 24.928 | 6 | 0 | 0 |
| D | 3,9 y 9,6 % | 42,2 y 94,1 % | 133 | 13 | 0 | 64.151 | 635 | 0 | 0 |
| E | 0,6 y 8,1 % | 8,1 y 27,0 % | 148 | 3 | 0 | 36.344 | 0 | 0 | 0 |
| F | 3,1 y 7,6 % | 42,2 y 90,6 % | 160 | 14 | 0 | 64.831 | 0 | 0 | 0 |
| G | 11,0 y 29,3 % | 36,1 y 59,0 % | 121 | 16 | 0 | 121 | 10 | 0 | 0 |
<!-- fin -->

Los tres objetivos se cumplen de A a F. En los picos de D, la proporción de rechazos llega a pasar del 1 % en algunos tramos, aunque en el total queda en el 0,98 %. G no es una prueba de capacidad y se comenta aparte. El tiempo no crece de A a C: con esa carga el equipo va sobrado y las pausas entre acciones, no el servidor, marcan el ritmo.

| Clase de error | Peticiones en C y D |
|---|---|
| Límite propio del asistente (429) | Todas |
| Infraestructura, tiempo agotado o conexión | Ninguna |
| Aplicación (5xx) | Ninguna |
| Proveedor de IA | Ninguna: no interviene |
| Sesión o permisos (401, 403) | Ninguna |

**Todos los errores de C y D son respuestas 429 del asistente**, el límite de 20 consultas por minuto y persona, que salta porque cientos de usuarios virtuales comparten tres cuentas. No hubo errores 5xx ni tiempos de espera agotados.

## Perfil D: picos progresivos

Cada pico dura 45 segundos y entre uno y otro se vuelve a 20 usuarios. Los percentiles son la mediana de los percentiles de cada segundo, no el percentil del tramo completo.

<!-- tabla:picos -->
| Usuarios | Pet./s | P50 | P95 | P99 | Máx. | Errores | CPU del equipo (máx.) | Conexiones activas (máx.) | En espera (máx.) | P95 al volver a 20 |
|---|---|---|---|---|---|---|---|---|---|---|
| 100 | 39 | 10 | 57 | 116 | 172 | 0 | 21 % | 1 | 0 | 74 |
| 200 | 80 | 11 | 57 | 111 | 181 | 6 | 32 % | 6 | 0 | 57 |
| 300 | 118 | 10 | 63 | 111 | 232 | 29 | 58 % | 5 | 0 | 58 |
| 400 | 159 | 11 | 65 | 113 | 185 | 81 | 61 % | 8 | 0 | 72 |
| 500 | 200 | 13 | 77 | 125 | 365 | 98 | 68 % | 9 | 0 | 80 |
| 600 | 239 | 15 | 101 | 172 | 555 | 99 | 94 % | 12 | 0 | · |
<!-- fin -->

**Dos P95 distintos para D, y los dos son ciertos.** 77 ms es el de las 64.786 peticiones de todo el perfil, incluidos los descansos con 20 usuarios. 101 ms es la mediana del P95 de cada segundo mientras había 600 usuarios. Para valorar el pico hay que usar el segundo.

**No se ha encontrado el punto de degradación.** Hasta 600 usuarios el P95 sube, pero sigue muy por debajo del objetivo, ninguna petición espera conexión y el tiempo vuelve a su valor al bajar la carga. Lo primero que se acerca al límite es la CPU del equipo, y la mayor parte la gasta el generador de carga: la aplicación no pasó del 10 % de media en ninguna muestra ([datos](performance/D-servidor.md)). El resto lo comparten PostgreSQL y el generador.

Buscar el límite real exige generar la carga desde otra máquina. No se ha seguido subiendo porque, a partir de aquí, se mediría al generador.

## Perfil F: los mismos picos, con una cuenta por persona

En D, cientos de usuarios comparten tres cuentas y agotan la cuota de una sola persona, algo que no pasa en un despacho. F repite los picos con 600 cuentas distintas y **los límites normales de producción**. Las sesiones se crean directamente en la base local, porque el límite de accesos por dirección impediría abrir 600 desde un solo equipo.

<!-- tabla:picos-F -->
| Usuarios | Pet./s | P50 | P95 | P99 | Máx. | Errores | CPU del equipo (máx.) | Conexiones activas (máx.) | En espera (máx.) | P95 al volver a 20 |
|---|---|---|---|---|---|---|---|---|---|---|
| 100 | 39 | 8 | 57 | 141 | 172 | 0 | 18 % | 2 | 0 | 54 |
| 200 | 80 | 7 | 59 | 141 | 189 | 0 | 28 % | 7 | 0 | 56 |
| 300 | 119 | 8 | 63 | 150 | 256 | 0 | 55 % | 6 | 0 | 67 |
| 400 | 157 | 8 | 73 | 168 | 284 | 0 | 62 % | 9 | 0 | 63 |
| 500 | 197 | 9 | 87 | 191 | 452 | 0 | 75 % | 8 | 0 | 83 |
| 600 | 239 | 10 | 105 | 202 | 656 | 0 | 86 % | 11 | 0 | · |
<!-- fin -->

**Ningún error en 64.831 peticiones.** Los 635 rechazos de D venían del modo de medir y no de la aplicación: con una cuenta por persona no salta ningún límite.

El P95 con 600 usuarios es de 105 ms, parecido al de D. Una de cada diez cuentas ve todo el despacho y el resto, 75 expedientes, así que la comprobación de permisos trabaja más que en D.

**Esto no garantiza 600 usuarios en producción.** Es lo que hizo este equipo durante 45 segundos por pico, sin red y con pausas de 2 a 5 segundos entre acciones.

## Perfil G: el límite del asistente

Medición original. La del código final está en [Latencia del asistente](#latencia-del-asistente).

Una persona hace 30 preguntas seguidas mientras otras 20 trabajan con normalidad.

<!-- tabla:operaciones-G -->
| Operación | Peticiones | Media | P50 | P95 | P99 | Máx. | Errores |
|---|---|---|---|---|---|---|---|
| Otra persona a la vez | 100 | 296 | 275 | 565 | 578 | 581 | 0 |
| Todas | 131 | 251 | 243 | 562 | 576 | 581 | 0 |
| Dentro del límite | 20 | 157 | 116 | 441 | 573 | 573 | 0 |
| Otra pantalla tras el límite | 1 | 43 | 43 | 43 | 43 | 43 | 0 |
| Por encima del límite | 10 | 6 | 4 | 22 | 22 | 22 | 0 |
<!-- fin -->

- A quien se excede se le responden 20 preguntas y se rechazan 10 con un 429 inmediato, que aquí es la respuesta correcta. El resto de la aplicación le sigue funcionando.
- Ninguna de las 100 preguntas de los demás falló.
- **Con 21 personas preguntando en el mismo segundo, recién arrancada la aplicación, el P95 del asistente fue de 565 ms**, por encima del objetivo de 500 ms de las operaciones normales. En uso repartido se queda en 147 ms (perfil E).

## Latencia del asistente

El objetivo es un P95 inferior a 500 ms. Con 21 preguntas simultáneas, G daba 562.

**Dónde se iba el tiempo.** Rondas de 21 preguntas en el mismo instante, 12 antes y 20 después, con una copia que anota cada tramo. P95 en milisegundos, sin contar la primera ronda:

| Tramo | Antes | Código final |
|---|---|---|
| Buscar texto en los documentos | 553 | 85 |
| Comparar vectores (sin expediente elegido) | 0 | 0 |
| Cálculo, preparación y guardado | Unos pocos | Entre 18 y 27 cada uno |
| **Respuesta completa** | **580** | **118** |

La mediana de la respuesta completa bajó de 387 a 58 ms. Los tramos cortos suben porque ahora las 21 preguntas llegan a ellos a la vez y se reparten la CPU. Con un expediente elegido, buscar texto y comparar vectores tarda unos 3 ms cada cosa (32 consultas).

Antes, el 97 % del tiempo era una sola consulta, que puntuaba todos los fragmentos del despacho antes de descartar los que la persona no puede ver. Ahora decide primero qué documentos son visibles. Devuelve las mismas 60 coincidencias con la misma relevancia. En modo local no hay proveedor ni primer fragmento que medir: la respuesta llega entera.

**El primer intento empeoró el uso normal, y se detectó al repetir la carga.** Las ráfagas mejoraban, pero con 100 usuarios trabajando la mediana del asistente pasó de 99 a 647 ms. PostgreSQL prepara un plan reutilizable cuando una conexión repite la consulta unas diez veces, y ese plan esperaba un único documento visible. La consulta incluye ahora solo los filtros que se usan. `AssistantIT` repite la búsqueda 24 veces sobre 4.000 documentos: con el fallo pasaba de 17 a 620 ms, y ahora se mantiene entre 11 y 19.

Perfil G, recién arrancada la aplicación:

<!-- tabla:final-G -->
| Operación | Antes: P50, P95 y máx. | Código final: P50, P95 y máx. |
|---|---|---|
| Todas | 243, 562 y 581 | 66, 299 y 300 |
| Otra persona a la vez | 275, 565 y 581 | 83, 299 y 300 |
| Dentro del límite | 116, 441 y 573 | 23, 168 y 296 |
| Por encima del límite | 4, 22 y 22 | 3, 7 y 7 |
| Otra pantalla tras el límite | 43, 43 y 43 | 38, 38 y 38 |
<!-- fin -->

Dos minutos con 100 usuarios:

<!-- tabla:final -->
| Operación | Antes, P95 y P99 | Primer intento, P95 y P99 | Código final, P95 y P99 |
|---|---|---|---|
| Asistente (modo local) | 158 y 179 | 1.403 y 1.740 | 76 y 84 |
| Inicio | 82 y 175 | 159 y 180 | 160 y 179 |
| Buscador general | 160 y 174 | 148 y 164 | 150 y 159 |
| Todas | 74 y 311 | 65 y 597 | 62 y 81 |
| Tareas | 57 y 61 | 60 y 69 | 53 y 59 |
| Agenda del mes | 361 y 376 | 60 y 83 | 55 y 62 |
| Plazos | 49 y 52 | 56 y 64 | 47 y 51 |
| Lista de expedientes | 35 y 39 | 38 y 47 | 32 y 37 |
| Documentos | 26 y 30 | 29 y 36 | 22 y 25 |
| Lista de clientes | 18 y 20 | 18 y 20 | 16 y 19 |
| Buscar clientes | 10 y 16 | 10 y 15 | 10 y 12 |
| Expediente | 7 y 10 | 8 y 15 | 8 y 10 |
| Registrar actuación | 6 y 7 | 6 y 12 | 5 y 7 |
| Bitácora | 4 y 5 | 4 y 7 | 4 y 5 |
<!-- fin -->

Cada prueba se hizo una vez. En «Antes», la agenda aún no tenía corregida la comparación de fechas que se explica en [el efecto de V5](#efecto-de-la-migración-v5), así que su mejora no viene de este cambio.

## Cambios posteriores a la carga

| Archivo | Cambio | Efecto esperado y comprobación |
|---|---|---|
| `Retriever` | Búsqueda del asistente | Medido arriba |
| `ErrorHandler`, `SessionFilter` | Descargas cortadas y servicios caídos responden 503 | Solo actúan al fallar. Ningún error en la prueba final |
| `NoticeController` | Una anotación de validación | Sin coste apreciable. Fuera de los perfiles |
| `AuthService`, `Mailer` | El correo de recuperación se envía en segundo plano | Fuera de los perfiles. La respuesta ya no espera al servidor de correo |
| `StorageConfig` | Avisos y comprobaciones de S3 | No interviene: la carga usa disco local |
| `application.yml` | Tope de rutas con métricas, salud con base de datos y opciones de correo | Incluido en la prueba final |

El 30 de diciembre el buscador general empezó a mirar también en actuaciones y mensajes. Repetida la prueba corta, su P50 pasa de 56 a 77 ms y su P95 sigue en 151.

La prueba final de 2 minutos con 100 usuarios se hizo con todos estos cambios: ningún error y ninguna mediana peor. No sustituye a los 30 minutos de E ni a los picos de D y F.

**El P95 de «Inicio» sube de 82 a 160 ms** en esta prueba, aunque su mediana baja de 65 a 61. Sus tiempos forman dos grupos: casi todos rondan 60 ms y unos pocos, 165. Ese grupo lento ya estaba en todos los perfiles, con un P99 entre 160 y 214 ms. Aquí pasa de estar por debajo del 5 % de las peticiones a estar por encima, y arrastra el P95. La misma duplicación ocasional aparece al ejecutar una consulta suelta contra PostgreSQL, sin la aplicación. La causa no se ha determinado.

## Perfil E: 30 minutos seguidos

<!-- tabla:resistencia -->
| Tramo | Pet./s | P50 | P95 | P99 | Errores | Heap mín. tras limpiar (MB) | Heap máx. (MB) | Hilos | Conexiones activas (máx.) | Esperas agotadas |
|---|---|---|---|---|---|---|---|---|---|---|
| 0 a 5 min | 20 | 9 | 57 | 76 | 0 | 70 | 146 | 40 | 3 | 0 |
| 5 a 10 min | 20 | 9 | 56 | 117 | 0 | 69 | 146 | 40 | 3 | 0 |
| 10 a 15 min | 20 | 12 | 56 | 116 | 0 | 70 | 148 | 40 | 3 | 0 |
| 15 a 20 min | 20 | 10 | 56 | 118 | 0 | 70 | 147 | 40 | 3 | 0 |
| 20 a 25 min | 20 | 11 | 56 | 118 | 0 | 69 | 145 | 41 | 3 | 0 |
| 25 a 30 min | 20 | 10 | 55 | 80 | 0 | 69 | 146 | 41 | 3 | 0 |
<!-- fin -->

**36.344 peticiones en 30 minutos y ningún error.** El tiempo de respuesta y la memoria son iguales en el último tramo y en el primero: no hay indicios de fugas de memoria, de hilos ni de conexiones en ese plazo. Media hora no permite descartar un problema que tarde días en aparecer.

## Operaciones normales

Perfil C, 100 usuarios.

<!-- tabla:operaciones-C -->
| Operación | Peticiones | Media | P50 | P95 | P99 | Máx. | Errores |
|---|---|---|---|---|---|---|---|
| Buscador general | 1.115 | 60 | 52 | 150 | 156 | 169 | 0 |
| Asistente (modo local) | 442 | 114 | 119 | 146 | 162 | 168 | 6 |
| Inicio | 1.673 | 59 | 55 | 78 | 160 | 189 | 0 |
| Todas | 24.934 | 19 | 10 | 57 | 128 | 189 | 6 |
| Tareas | 997 | 36 | 35 | 46 | 55 | 63 | 0 |
| Plazos | 1.063 | 29 | 30 | 40 | 50 | 57 | 0 |
| Agenda del mes | 1.147 | 31 | 28 | 40 | 45 | 53 | 0 |
| Lista de expedientes | 4.548 | 20 | 19 | 28 | 34 | 56 | 0 |
| Documentos | 819 | 15 | 14 | 20 | 25 | 33 | 0 |
| Lista de clientes | 1.260 | 10 | 10 | 14 | 17 | 23 | 0 |
| Buscar clientes | 1.139 | 6 | 6 | 8 | 10 | 15 | 0 |
| Expediente | 4.526 | 5 | 5 | 6 | 8 | 31 | 0 |
| Registrar actuación | 1.679 | 3 | 3 | 5 | 7 | 10 | 0 |
| Bitácora | 4.526 | 2 | 2 | 3 | 4 | 11 | 0 |
<!-- fin -->

## IA y documentos, aparte

<!-- tabla:ia -->
| Perfil | Consultas | Respondidas | Rechazadas por el límite | P50 | P95 | Máx. |
|---|---|---|---|---|---|---|
| A | 124 | 124 | 0 | 148 | 163 | 184 |
| B | 206 | 206 | 0 | 139 | 178 | 198 |
| C | 442 | 436 | 6 | 119 | 146 | 168 |
| D | 1.088 | 453 | 635 | 3 | 228 | 564 |
| E | 609 | 609 | 0 | 120 | 147 | 180 |
| F | 1.078 | 1.078 | 0 | 185 | 398 | 656 |
<!-- fin -->

- **Asistente en modo local:** busca en 20.000 fragmentos y responde sin modelo generativo. Esta tabla es anterior a la mejora de la búsqueda; con el código final, y 100 usuarios, el P50 es de 43 ms y el P95 de 76 ([detalle](#latencia-del-asistente)). En D los tiempos incluyen los rechazos, que son inmediatos, así que sus percentiles no describen una respuesta real.
- **Asistente con un proveedor:** no medido. Dependería sobre todo del proveedor. Mientras se espera su respuesta no se retiene ninguna conexión a la base.
- **Lectura de documentos y OCR:** van en segundo plano, fuera de la petición, y no se han medido bajo carga.

## Efecto de la migración V5

Misma prueba de 2 minutos con 100 usuarios, mismo equipo, misma configuración y mismo volumen inicial.

<!-- tabla:comparativa -->
| Perfil | Peticiones | Pet./s | Media | P50 | P95 | P99 | Máx. | Errores |
|---|---|---|---|---|---|---|---|---|
| Con V4 (sin V5) | 4.989 | 38,4 | 55 | 22 | 257 | 308 | 343 | 0 |
| Con V5 | 5.079 | 39,1 | 27 | 11 | 74 | 311 | 380 | 0 |
<!-- fin -->

Por operación, P95 en milisegundos:

<!-- tabla:comparativa-operaciones -->
| Operación | P95 con V4 | P95 con V5 | P95 en el perfil C |
|---|---|---|---|
| Lista de expedientes | 310 | 35 | 28 |
| Agenda del mes | 298 | 361 | 40 |
| Todas | 257 | 74 | 57 |
| Asistente (modo local) | 152 | 158 | 146 |
| Buscador general | 108 | 160 | 150 |
| Inicio | 102 | 82 | 78 |
| Lista de clientes | 93 | 18 | 14 |
| Tareas | 54 | 57 | 46 |
| Plazos | 49 | 49 | 40 |
| Documentos | 36 | 26 | 20 |
| Buscar clientes | 17 | 10 | 8 |
| Expediente | 7 | 7 | 6 |
| Bitácora | 4 | 4 | 3 |
| Registrar actuación | 4 | 6 | 5 |
<!-- fin -->

- **Mejora comprobada:** los listados que recorrían la tabla entera por la política de aislamiento ya usan el índice.
- **Lo que V5 empeoró un poco:** el buscador general y la búsqueda de tareas. A cambio, la lista de expedientes, la pantalla más usada, pasó de ser la más lenta a una de las rápidas.
- **Lo que V5 no arregló:** la agenda. Una comparación entre tipos de fecha distintos impedía estimar bien las filas. Se corrigió después, y por eso el P99 total solo baja en la serie A a E.
- **Diferencias entre ambas mediciones:** la segunda usó la misma base actualizada de V4 a V5, con las actuaciones que había escrito la primera (menos del 1 %). Cada una se hizo una sola vez, así que diferencias de pocos milisegundos no significan nada.

## Consultas revisadas

Con `EXPLAIN (ANALYZE, BUFFERS)`, como el rol de la aplicación y con RLS activa. Cada consulta se ejecutó cinco veces y se da la mediana, en milisegundos. «V2» repone la política antigua dentro de una transacción que se deshace. Los planes completos están en [performance/planes.md](performance/planes.md).

| Consulta | Con V2 | Con V5 |
|---|---|---|
| Lista de expedientes, página 21 | 42,4 | 7,6 |
| Buscar expedientes por texto | 1,7 | 1,8 |
| Buscador general, clientes | 0,0 | 0,1 |
| Buscador general, tareas | 2,3 | 4,9 |
| Buscador general, documentos | 10,1 | 8,6 |
| Actividad reciente | 19,5 | 21,1 |
| Agenda del mes | 1,6 | 1,1 |
| Fragmentos de documentos por texto | 30,4 | 31,1 |

**La mejora está concentrada en una consulta**, la lista de expedientes, que calcula el próximo plazo de cada uno. Ambas columnas miden exactamente la misma consulta, incluida esa subconsulta. Las demás quedan igual o cambian en pocos milisegundos.

Por eso el descenso del P95 total de 257 a 74 ms **no se puede atribuir entero a V5**: son dos ejecuciones distintas, una por versión, y parte de la diferencia puede ser variación entre ellas. Lo que sí está probado con la misma consulta y los mismos datos es el paso de 42,4 a 7,6 ms.

## Consistencia y aislamiento

Comprobado después de los 30 minutos de E, sobre una base que solo había recibido esa carga ([detalle](performance/integridad.md)):

- Las 2.455 actuaciones y las 609 consultas que la aplicación dio por buenas están guardadas, ni una más ni una menos.
- Los datos anteriores siguen intactos: 5.000 clientes, 8.000 expedientes, 40.000 actuaciones y 4.000 facturas.
- Ninguna fila huérfana en 158 claves foráneas ni referencia a otro despacho en 75 relaciones.
- Ningún duplicado, interbloqueo ni bloqueo pendiente.

El aislamiento con dos despachos trabajando a la vez se prueba aparte, en `IsolationIT`.

## Límites de esta medición

- Un solo equipo y sin red: no mide latencia, TLS ni disco compartido.
- No se ha medido un proveedor de IA real. S3, antivirus y correo se miden en el [informe de estrés](STRESS_REPORT.md), dentro de Docker.
- La lectura de documentos grandes y el OCR no forman parte de los perfiles.
- El tiempo de los percentiles por segundo no sirve para sumar tramos.
