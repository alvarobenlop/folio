# Informe final del recorrido de 27 pasos

Una abogada, una clienta y unos datos inventados que la propia prueba crea ([journey.spec.ts](../frontend/e2e/journey.spec.ts)), en Microsoft Edge contra la aplicación entera. La tabla la rellena `python tools/testreport.py`.

## Resultado

| Ejecución | Fecha | Pasos | Conjunto de navegador |
|---|---|---|---|
| Primera, con dos fallos | 29/12/2026, 17:53 | Detenida en el 5 y, después, en el 12 | No llegó a completarse |
| Primera correcta | 29/12/2026, 20:08 ([informe original](E2E_REPORT.md)) | 27 de 27 | 49 de 49 |
| Contra los contenedores de Docker, con correo por SMTP | 30/12/2026, 01:08, por HTTPS ([informe](DOCKER_REPORT.md)) | 27 de 27 | 49 de 49 |
| Final, en una copia limpia | La de la tabla siguiente | 27 de 27 | 50 de 50 |

<!-- tabla:recorrido -->
| Paso | Qué se hace | Segundos | Nota |
|---|---|---|---|
| 1 | Inicio de sesión | 1,0 |  |
| 2 | Segundo factor | 0,9 |  |
| 3 | Panel de inicio | 0,0 |  |
| 4 | Alta de cliente | 0,5 |  |
| 5 | Comprobación de conflictos | 0,4 |  |
| 6 | Apertura del expediente | 0,3 |  |
| 7 | Partes | 0,5 |  |
| 8 | Asignación de otro abogado | 1,1 |  |
| 9 | Subida de una notificación judicial | 0,9 |  |
| 10 | Extracción del contenido | 0,0 | Lector por reglas de Folio, en el propio equipo |
| 11 | Análisis asistido | 0,1 | Modo local, sin proveedor externo |
| 12 | Propuesta de plazo | 0,5 |  |
| 13 | Confirmación de la fecha por una persona | 0,2 |  |
| 14 | Resumen del expediente | 0,5 | Modo local, sin proveedor externo |
| 15 | Tarea | 1,1 |  |
| 16 | Actuación en la bitácora | 0,6 |  |
| 17 | Agenda | 0,4 |  |
| 18 | Presupuesto | 1,1 |  |
| 19 | Horas y gastos | 1,3 |  |
| 20 | Factura de demostración | 0,8 | Factura interna. No se remite a la AEAT ni cumple VeriFactu |
| 21 | Cobro | 0,1 | Apunte manual, sin pasarela de pago |
| 22 | Compartir un documento con la clienta | 0,7 |  |
| 23 | Entrada de la clienta en el portal | 1,6 | El correo se guarda en la bandeja de pruebas, sin SMTP real |
| 24 | Consulta de la información compartida | 1,8 |  |
| 25 | Aislamiento de la clienta y de otro despacho | 0,2 |  |
| 26 | Auditoría | 0,9 |  |
| 27 | Historial completo | 0,9 |  |

**27 de 27 pasos superados.** Ejecutado el 30/12/2026 02:39.
<!-- fin -->

El tiempo incluye el navegador y las esperas de la prueba. No es una medida de rendimiento.

## Los dos fallos y su causa

### Paso 5: la comprobación de conflictos detenía el alta

**No era un defecto de la aplicación.** La prueba generaba apellidos casi iguales en cada ejecución. Desde la segunda, el buscador encontraba a la clienta de la anterior y pedía decidir, que es lo que debe hacer con dos nombres muy parecidos.

- **Corrección:** la prueba usa apellidos sin parecido entre sí. El algoritmo y su umbral no se han tocado.
- **Por qué no bajar la sensibilidad:** un aviso de más cuesta un minuto; un conflicto sin detectar puede obligar a renunciar al asunto.

| Caso | Resultado esperado | Dónde se comprueba |
|---|---|---|
| Mismo nombre | Aviso | `CrmAndCasesIT` |
| Nombre con erratas o sin tildes | Aviso | `CrmAndCasesIT` |
| Mismo NIF con otro nombre | Aviso | `CrmAndCasesIT` |
| Representante, empresa vinculada y antigua parte contraria | Aviso | `CrmAndCasesIT` |
| Tres nombres ajenos | Sin aviso | `CrmAndCasesIT` |
| Decidir dos veces sobre lo mismo, o sin permiso | Rechazado | `CrmAndCasesIT` |
| Parte contraria que ya es cliente, desde la pantalla | Exige decidir y motivar | Pasos 5 y 6, y `scenarios.spec.ts` |

La búsqueda compara escrituras, no personas. No reconoce un apodo ni un cambio de apellidos si no comparten NIF, y puede avisar de dos personas distintas con nombres parecidos. Por eso decide siempre alguien.

### Paso 12: no aparecía la propuesta de plazo

**Sí había defectos reales.** El primero explica que faltara la propuesta. Los demás aparecieron al corregirlo.

| Causa | Efecto | Corrección | La vigila |
|---|---|---|---|
| Los patrones del lector no trataban igual las mayúsculas con tilde | «VEINTE DÍAS» no se leía como plazo y no se proponía nada | Los patrones reconocen mayúsculas y minúsculas con tilde | `LegalReaderTest` |
| El panel de revisión compartía estilos con el menú de navegación | Salía oscuro y no se veía por debajo de 1024 píxeles | Estilo propio | `drawers.spec.ts`, en cuatro tamaños |
| El visor de PDF cambiaba de alto al cargar | Lo que había debajo se movía mientras se pulsaba | Hueco reservado desde el principio | Paso 12 |
| La pantalla esperaba el cálculo del plazo con otra forma | Abrir un plazo creado desde una notificación la dejaba en blanco | Tipo y lectura corregidos | Paso 13 y `npm run contract` |

Además, Playwright desplazaba y pulsaba en el mismo instante, y el clic caía sobre el visor de PDF. Una persona no puede hacerlo, así que se corrigió la prueba: primero desplaza y luego pulsa.

No se ha añadido ningún plazo ficticio. La propuesta sale del texto de la notificación, la regla la elige la abogada y la fecha nace «sin confirmar».

## Comprobaciones negativas

Dentro del recorrido:

| Paso | Qué se intenta | Resultado |
|---|---|---|
| 1 | Consultar expedientes solo con la contraseña, sin segundo factor | 403 |
| 5 | Abrir el expediente con un conflicto sin decidir | No se crea nada |
| 12 y 13 | Tratar el plazo propuesto como definitivo | Sigue «sin confirmar» hasta que alguien lo revisa |
| 25 | La clienta y otro despacho piden el expediente | No reciben ningún dato |
| Todos | Errores en la consola o respuestas inesperadas del servidor | Hacen fallar la prueba |

El resto de permisos se comprueba ruta a ruta en [SECURITY_REPORT](SECURITY_REPORT.md#control-de-acceso).

## Qué es simulado

| Parte | En esta prueba |
|---|---|
| Asistente, análisis y resumen | Modo local, por reglas y búsqueda. No interviene ningún modelo generativo |
| Correo | Modo demostración: el mensaje se guarda en disco |
| Notificación judicial | Un PDF inventado que se sube a mano. No hay conexión con LexNET |
| Factura | Documento interno. No se remite a la AEAT ni cumple VeriFactu |
| Cobro | Apunte manual, sin pasarela de pago |
