# Informe de estrés en Docker

Hecho la noche del 29 al 30 de diciembre de 2026 contra los contenedores de Folio, con PostgreSQL 17.12, RustFS (S3), ClamAV y Mailpit de verdad. Las tablas las rellena `python loadtest/estres.py`. Los perfiles A a G, medidos fuera de Docker, están en [PERFORMANCE_REPORT](PERFORMANCE_REPORT.md).

## En pocas palabras

- **60 personas tramitando asuntos completos a la vez**, sin pausas largas: ningún error y P95 muy por debajo de los 500 ms.
- **Límite de este equipo: unas 600 personas** consultando a la vez. A partir de ahí la base ocupa los 12 núcleos y se forman colas.
- **Cortar servicios de golpe en plena carga no pierde ni duplica nada** de lo que Folio había confirmado.
- **Docker necesita memoria.** Con 1,9 GB todo se atasca al llegar a 60 personas. Con 8 GB, no.

## Cómo se ha medido

- **Un solo equipo:** los contenedores y el generador de carga comparten 12 núcleos y Windows 11. Docker, con 8 GB. En un servidor real las cifras cambiarán.
- **Datos:** el despacho grande de siempre, con 5.000 clientes, 8.000 expedientes y 20.000 fragmentos de documentos, más lo que crea cada prueba.
- **Dos clases de persona virtual.** Una consulta y busca, con pausas de 2 a 5 segundos. La otra tramita un asunto de principio a fin en 25 pasos: cliente, expediente, documento de 50 KB que se vuelve a descargar y se compara, plazo, tarea, cita, horas, suplido, factura, cobro repetido a propósito, PDF, asistente, correo con adjunto e informe.
- **Simulado:** el asistente va en modo local, sin proveedor de IA. El correo llega a un buzón de pruebas.

## Asuntos completos

Cinco escalones de 40 segundos:

<!-- tabla:funciones -->
| Personas a la vez | Peticiones/s | P50 | P95 | P99 | Máx. | Errores | CPU del equipo | Peticiones en espera | Memoria: aplicación y base |
|---|---|---|---|---|---|---|---|---|---|
| 5 | 18 | 7 | 68 | 100 | 137 | 0 | 9 % | 0 | 702 y 454 MB |
| 10 | 38 | 6 | 48 | 97 | 125 | 0 | 9 % | 0 | 740 y 463 MB |
| 20 | 75 | 6 | 44 | 96 | 124 | 0 | 14 % | 0 | 786 y 473 MB |
| 40 | 148 | 6 | 47 | 110 | 171 | 0 | 26 % | 0 | 815 y 520 MB |
| 60 | 221 | 6 | 65 | 136 | 202 | 0 | 41 % | 0 | 922 y 572 MB |
<!-- fin -->

Cada operación, sumando los cinco:

<!-- tabla:operaciones -->
| Operación | Veces | P50 | P95 | P99 | Máx. | Errores |
|---|---|---|---|---|---|---|
| Todas | 24.855 | 6 | 63 | 130 | 390 | 0 |
| Informe económico en PDF | 1.060 | 112 | 160 | 178 | 217 | 0 |
| Alta de cliente | 1.098 | 45 | 63 | 77 | 102 | 0 |
| Resumen del expediente | 1.063 | 41 | 62 | 73 | 88 | 0 |
| Subir documento de 50 KB | 1.086 | 18 | 28 | 36 | 311 | 0 |
| Enviar correo con adjunto | 1.062 | 18 | 26 | 35 | 89 | 0 |
| Asistente sobre el expediente | 1.063 | 12 | 22 | 29 | 48 | 0 |
| Alta de expediente | 1.096 | 9 | 15 | 22 | 33 | 0 |
| Factura en PDF | 1.075 | 9 | 15 | 21 | 390 | 0 |
| Catálogos | 60 | 6 | 12 | 15 | 15 | 0 |
| Emitir factura | 1.076 | 6 | 11 | 15 | 24 | 0 |
| Encontrar al cliente | 1.062 | 6 | 11 | 15 | 26 | 0 |
| Calcular y crear plazo | 1.079 | 6 | 10 | 14 | 27 | 0 |
| Preparar factura | 1.076 | 6 | 10 | 14 | 22 | 0 |
| Descargar y comparar | 1.086 | 5 | 8 | 12 | 17 | 0 |
| Confirmar plazo | 1.079 | 5 | 8 | 11 | 37 | 0 |
| Cobro | 1.076 | 5 | 8 | 13 | 19 | 0 |
| Enlace de descarga | 1.086 | 4 | 7 | 10 | 13 | 0 |
| Registrar horas | 1.076 | 4 | 7 | 10 | 25 | 0 |
| Escribir mensaje | 1.063 | 4 | 7 | 11 | 28 | 0 |
| Reglas de plazo | 60 | 3 | 6 | 10 | 10 | 0 |
| Crear cita | 1.079 | 3 | 6 | 9 | 15 | 0 |
| Crear tarea | 1.079 | 3 | 5 | 10 | 13 | 0 |
| Registrar suplido | 1.076 | 3 | 5 | 8 | 19 | 0 |
| Cobro repetido | 1.076 | 3 | 5 | 8 | 11 | 0 |
| Preparar mensaje | 1.063 | 3 | 5 | 9 | 19 | 0 |
<!-- fin -->

## Dónde está el límite

Personas consultando y registrando actuaciones, en escalones de 30 segundos sin descanso:

<!-- tabla:limite -->
| Personas a la vez | Peticiones/s | P50 | P95 | P99 | Máx. | Errores | CPU del equipo | Peticiones en espera | Memoria: aplicación y base |
|---|---|---|---|---|---|---|---|---|---|
| 200 | 81 | 9 | 79 | 94 | 119 | 0 | 23 % | 0 | 926 y 609 MB |
| 400 | 163 | 16 | 98 | 125 | 324 | 0 | 59 % | 0 | 868 y 731 MB |
| 600 | 246 | 36 | 189 | 285 | 674 | 0 | 92 % | 5 | 869 y 791 MB |
| 800 | 256 | 620 | 1.618 | 2.275 | 4.000 | 0 | 95 % | 208 | 864 y 855 MB |
| 1.000 | 250 | 1.329 | 3.771 | 5.540 | 19.353 | 0 | 95 % | 432 | 899 y 852 MB |
| 1.500 | 258 | 2.925 | 7.770 | 12.218 | 19.921 | 369 | 95 % | 889 | 1.117 y 874 MB |
| 2.000 | 380 | 3.327 | 8.792 | 13.766 | 24.192 | 3.810 | 94 % | 970 | 1.122 y 876 MB |
<!-- fin -->

- **Hasta 600 se cumplen los objetivos** (P95 inferior a 500 ms, P99 inferior a 1.500 y menos del 1 % de errores).
- **El freno es la CPU de la base de datos**, no la aplicación. Unas 250 peticiones por segundo es lo que da este equipo.
- **Por encima falla de forma controlada:** quien no consigue conexión en cinco segundos recibe un 503. No se corrompió ningún dato.
- **Se recupera sola:** la prueba siguiente, 15 segundos después, dio tiempos normales.

A partir de 1.500 personas, la mayoría de los errores son conexiones cerradas antes de responder. No se ha determinado si las corta la aplicación o el reenvío de puertos de Docker Desktop.

## Caídas en plena carga

Con 60 personas consultando y 10 tramitando asuntos, [caidas.sh](../loadtest/caidas.sh) para los servicios sin avisar:

| Qué se corta | Efecto | Vuelve a responder en |
|---|---|---|
| Antivirus, 15 s | Solo se rechazan las subidas, con un aviso | Lo demás no se interrumpe |
| Base de datos, de golpe | Tres peticiones fallidas | 0,9 s |
| Almacén de documentos, reinicio | Ningún error | No se interrumpe |
| Aplicación, de golpe | Nada responde mientras arranca | 9,2 s |
| Aplicación, reinicio ordenado | Termina lo que estaba en curso y arranca | 9,2 s |

Detrás del proxy con HTTPS, ese reinicio no da errores: Caddy retiene las peticiones y la persona espera unos segundos (6,2 como máximo en la prueba, con una sola persona).

Lo confirmado y lo guardado coinciden:

<!-- tabla:caidas -->
| Dato | Confirmados a la persona | Guardados |
|---|---|---|
| Clientes | 423 | 423 |
| Documentos | 331 | 331 |
| Facturas emitidas | 320 | 320 |
| Cobros, enviados dos veces cada uno | 320 | 320 |
| Actuaciones | 347 | 347 |
<!-- fin -->

## Resistencia

60 personas consultando y 10 tramitando asuntos, 20 minutos seguidos, con una copia de seguridad a los ocho:

<!-- tabla:resistencia -->
| Tramo | Peticiones/s | P50 | P95 | P99 | Máx. | Errores | Memoria mínima del montón | Hilos | Contenedor de la aplicación | Base |
|---|---|---|---|---|---|---|---|---|---|---|
| 0 a 4 min | 50 | 7 | 81 | 132 | 237 | 0 | 80 MB | 47 | 856 MB | 457 MB |
| 4 a 8 min | 49 | 7 | 84 | 140 | 244 | 0 | 83 MB | 47 | 810 MB | 444 MB |
| 8 a 12 min | 49 | 7 | 80 | 152 | 213 | 0 | 79 MB | 47 | 810 MB | 457 MB |
| 12 a 16 min | 49 | 7 | 101 | 165 | 369 | 0 | 83 MB | 47 | 785 MB | 470 MB |
| 16 a 20 min | 49 | 7 | 99 | 190 | 342 | 0 | 83 MB | 47 | 788 MB | 522 MB |
<!-- fin -->

<!-- tabla:resistencia-total -->
En total, 71.725 peticiones, 0 errores, P95 de 90 ms y P99 de 171.
<!-- fin -->

- **Sin fuga de memoria apreciable:** el mínimo del montón y los hilos no crecen.
- **El P95 sube de 81 a 99 ms** mientras la base acumula miles de asuntos nuevos. Sigue lejos del objetivo.
- **La copia en plena carga** tardó 11,6 s (56 MB de base y 187 de documentos) sin provocar errores. Restaurada en otro proyecto en 31 s, supera las 16 comprobaciones, y los 400 documentos más recientes se descargan enteros.

## Consistencia

Tras cada prueba, [consistencia.sql](../loadtest/consistencia.sql) hace 16 comprobaciones: numeración de facturas y expedientes sin huecos ni repetidos, cadena de facturas intacta, importes, cobros contados una sola vez, documentos analizados, despachos sin cruces e interbloqueos.

<!-- tabla:consistencia -->
| Después de | Comprobaciones correctas | Incorrectas |
|---|---|---|
| caidas | 16 | 0 |
| funciones-2gb | 16 | 0 |
| G | 16 | 0 |
| limite | 16 | 0 |
| resistencia | 16 | 0 |
<!-- fin -->

En las dos primeras pruebas, la comprobación daba por malo un correo marcado como «No enviado» durante el atasco de memoria. Es el comportamiento correcto, porque conserva el motivo y se puede repetir. Se corrigió la comprobación y se retiraron esos dos recuentos.

## Repetición con la versión final

El 30 de diciembre por la mañana se repitió todo, menos la prueba con poca memoria, sobre una copia limpia con los archivos que se entregan ([detalle](performance/docker-repeticion.json)). La versión medida arriba no tenía aún la rentabilidad en los informes ni el buscador ampliado.

| Prueba | Peticiones | Errores | P95 | P99 | Comprobaciones de datos |
|---|---|---|---|---|---|
| Asuntos completos, de 5 a 60 personas | 24.424 | 0 | 72 ms | 277 ms | 16 de 16 |
| Límite: 600 personas consultando | Escalón de 30 s | 0 | 190 ms | 276 ms | 16 de 16 |
| Dos minutos con 100 personas | 5.009 | 0 | 70 ms | 108 ms | 16 de 16 |
| Resistencia, 10 minutos | 35.890 | 0 | 81 ms | 253 ms | 16 de 16 |
| Caídas en plena carga | 13.011 correctas | Los propios de cada corte | 96 ms | 258 ms | 16 de 16 |

- **El límite no cambia:** 600 personas dentro del objetivo, 1.000 sin errores pero con esperas de segundos, y rechazos a partir de 1.500.
- **El informe económico en PDF es el doble de lento:** su P50 pasa de 112 a 231 ms, porque ahora calcula rentabilidad y gastos. Por eso sube el P99 general. Sigue dentro del objetivo.
- **Caídas:** la base vuelve en 1,4 s y la aplicación en 8,9. Clientes, facturas, cobros y actuaciones coinciden uno a uno con lo confirmado.
- **Un documento de más:** 326 guardados y 325 confirmados. Hay documentos guardados enteros en el mismo segundo de los cortes de la aplicación, así que lo probable es que se guardara sin que llegara la respuesta. En ese caso la persona lo vería al volver a entrar; si lo sube otra vez, quedará repetido.

## Qué se corrigió gracias a estas pruebas

### El buscador era 12 veces más lento en Docker

La imagen oficial de PostgreSQL compila las consultas antes de ejecutarlas (JIT). En consultas de milisegundos eso cuesta mucho más de lo que ahorra: en la del buscador, 16,5 de 24,2 segundos eran compilación. El motor de desarrollo no lo incluye y por eso no se había visto. La aplicación lo desactiva ahora en sus conexiones, también con un PostgreSQL externo, y `IsolationIT` lo vigila.

Dos minutos con 100 personas, P95 y máximo en milisegundos:

<!-- tabla:jit -->
| PostgreSQL | Buscador: P95 y máx. | Inicio | Lista de expedientes | Todas |
|---|---|---|---|---|
| Con JIT | 807 y 933 | 69 y 164 | 42 y 192 | 59 y 933 |
| Sin JIT, código final | 64 y 92 | 55 y 115 | 26 y 65 | 52 y 115 |
<!-- fin -->

La primera fila se midió con 1,9 GB de memoria y la segunda con 8. Antes de ampliarla, sin JIT, el buscador daba 47 ms de P95: la mejora no viene de la memoria.

### Docker se quedaba sin memoria

La misma prueba de asuntos completos con los 1,9 GB que Docker Desktop tenía de serie:

<!-- tabla:funciones-2gb -->
| Personas a la vez | Peticiones/s | P50 | P95 | P99 | Máx. | Errores | CPU del equipo | Peticiones en espera | Memoria: aplicación y base |
|---|---|---|---|---|---|---|---|---|---|
| 5 | 18 | 7 | 60 | 87 | 103 | 0 | 8 % | 0 | 589 y 246 MB |
| 10 | 37 | 6 | 42 | 81 | 106 | 0 | 8 % | 0 | 606 y 248 MB |
| 20 | 76 | 5 | 38 | 84 | 102 | 0 | 13 % | 0 | 636 y 280 MB |
| 40 | 150 | 6 | 48 | 98 | 153 | 0 | 27 % | 0 | 688 y 315 MB |
| 60 | 2 | 2.675 | 15.902 | 15.902 | 29.700 | 44 | 49 % | 36 | 789 y 369 MB |
<!-- fin -->

La base estaba ociosa, esperando a una aplicación detenida porque el sistema movía memoria al disco. El antivirus ocupa cerca de 1 GB, y más mientras actualiza sus firmas. Con todo en marcha, los contenedores llegaron a unos 3 GB. **Reserve 4 GB como mínimo y 8 para trabajar.**

## Medidas descartadas

Una primera tanda se anuló porque dos cargas se ejecutaron a la vez por un error del guion de lanzamiento. Otra, porque el generador repetía NIF y Folio los rechazaba con razón. Ninguna aparece en las tablas.

## Límites

- Un solo equipo, sin red real de por medio. La carga no pasa por el proxy con HTTPS.
- Sin documentos grandes ni OCR bajo carga, y sin proveedor de IA.
- Veinte minutos no descartan una fuga de memoria muy lenta.
- Los 60 usuarios de asuntos completos trabajan en un mismo despacho. Es el peor caso para la numeración de facturas, pero no mide muchos despachos a la vez.
