# Informe del recorrido completo: primera ejecución correcta

> Se conserva como estaba. El resultado sobre el código final, el análisis de los dos fallos que hubo y las comprobaciones negativas están en [E2E_FINAL_REPORT.md](E2E_FINAL_REPORT.md).

Un solo recorrido de 27 pasos en Microsoft Edge contra la aplicación entera, con datos inventados que crea la propia prueba ([journey.spec.ts](../frontend/e2e/journey.spec.ts)).

<!-- tabla:recorrido -->
| Paso | Qué se hace | Segundos | Nota |
|---|---|---|---|
| 1 | Inicio de sesión | 0,9 |  |
| 2 | Segundo factor | 0,9 |  |
| 3 | Panel de inicio | 0,0 |  |
| 4 | Alta de cliente | 0,3 |  |
| 5 | Comprobación de conflictos | 0,3 |  |
| 6 | Apertura del expediente | 0,3 |  |
| 7 | Partes | 0,5 |  |
| 8 | Asignación de otro abogado | 0,6 |  |
| 9 | Subida de una notificación judicial | 0,9 |  |
| 10 | Extracción del contenido | 0,0 | Lector por reglas de Folio, en el propio equipo |
| 11 | Análisis asistido | 0,1 | Modo local, sin proveedor externo |
| 12 | Propuesta de plazo | 0,4 |  |
| 13 | Confirmación de la fecha por una persona | 0,2 |  |
| 14 | Resumen del expediente | 1,0 | Modo local, sin proveedor externo |
| 15 | Tarea | 1,1 |  |
| 16 | Actuación en la bitácora | 1,0 |  |
| 17 | Agenda | 0,4 |  |
| 18 | Presupuesto | 1,0 |  |
| 19 | Horas y gastos | 0,7 |  |
| 20 | Factura de demostración | 1,2 | Factura interna. No se remite a la AEAT ni cumple VeriFactu |
| 21 | Cobro | 0,1 | Apunte manual, sin pasarela de pago |
| 22 | Compartir un documento con la clienta | 1,1 |  |
| 23 | Entrada de la clienta en el portal | 1,9 | El correo se guarda en la bandeja de pruebas, sin SMTP real |
| 24 | Consulta de la información compartida | 0,7 |  |
| 25 | Aislamiento de la clienta y de otro despacho | 0,2 |  |
| 26 | Auditoría | 0,9 |  |
| 27 | Historial completo | 0,9 |  |

**27 de 27 pasos superados.** Ejecutado el 29/12/2026 20:08.
<!-- fin -->

El tiempo incluye lo que tarda el navegador y las esperas de la prueba. No es una medida de rendimiento: para eso está el [informe de rendimiento](PERFORMANCE_REPORT.md).

## Qué es simulado

| Parte | En esta prueba |
|---|---|
| Asistente, análisis y resumen | Modo local de Folio, por reglas y búsqueda. No interviene ningún modelo generativo |
| Correo | Modo demostración: el mensaje se guarda en disco |
| Notificación judicial | Un PDF inventado que se sube a mano. No hay conexión con LexNET |
| Factura | Documento interno. No se remite a la AEAT ni cumple VeriFactu |

## Las demás pruebas de extremo a extremo

Los escenarios sueltos, los módulos, el acceso y las pantallas están en [TEST_REPORT.md](TEST_REPORT.md#extremo-a-extremo).
