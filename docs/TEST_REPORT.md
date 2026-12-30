# Informe de pruebas

Las tablas las rellena `python tools/testreport.py` a partir de los informes de cada herramienta. El detalle, prueba a prueba, está en [reports/pruebas.json](reports/pruebas.json). Qué se prueba y por qué: [TEST_PLAN.md](TEST_PLAN.md).

## Resumen

Sobre el código final, el 30 de diciembre de 2026:

| Nivel | Pruebas | Superadas | Fallan | Omitidas |
|---|---|---|---|---|
| Servidor | 173 | 173 | 0 | 0 |
| Interfaz | 25 | 25 | 0 | 0 |
| Navegador | 50 | 50 | 0 | 0 |

Líneas cubiertas en el servidor: 84,3 %.

Las pruebas de navegador pasaron en su día sobre una copia limpia instalada con las órdenes del README. La primera vez fallaron 11 de pantallas, porque el README no advertía de que hay que subir el límite de peticiones para ejecutarlas. Ya lo advierte.

## Servidor

PostgreSQL 17 real, con el rol restringido y RLS activa.

<!-- tabla:backend -->
| Clase | Pruebas | Superadas | Fallan | Omitidas |
|---|---|---|---|---|
| AccessIT | 10 | 10 | 0 | 0 |
| AccountsIT | 7 | 7 | 0 | 0 |
| HostileTextTest | 25 | 25 | 0 | 0 |
| AssistantIT | 11 | 11 | 0 | 0 |
| AutomationsIT | 4 | 4 | 0 | 0 |
| BillingIT | 8 | 8 | 0 | 0 |
| CaseFileIT | 7 | 7 | 0 | 0 |
| CrmAndCasesIT | 7 | 7 | 0 | 0 |
| DataIT | 6 | 6 | 0 | 0 |
| DocumentsAndAgendaIT | 8 | 8 | 0 | 0 |
| ExternalServicesIT | 5 | 5 | 0 | 0 |
| IsolationIT | 5 | 5 | 0 | 0 |
| LeadsAndContactsIT | 2 | 2 | 0 | 0 |
| LegalIT | 2 | 2 | 0 | 0 |
| MatrixIT | 5 | 5 | 0 | 0 |
| PortalAndCommsIT | 5 | 5 | 0 | 0 |
| ProvidersIT | 8 | 8 | 0 | 0 |
| RealServerIT | 10 | 10 | 0 | 0 |
| SessionFilterTest | 1 | 1 | 0 | 0 |
| SecurityIT | 7 | 7 | 0 | 0 |
| CryptoTest | 3 | 3 | 0 | 0 |
| DeadlineCalculatorTest | 11 | 11 | 0 | 0 |
| LegalReaderTest | 12 | 12 | 0 | 0 |
| MoneyTest | 4 | 4 | 0 | 0 |
| **Total** | 173 | 173 | 0 | 0 |

Ejecutado el 30/12/2026 02:15.
<!-- fin -->

## Cobertura

Objetivo: más del 80 % de líneas en la lógica crítica.

<!-- tabla:criticas -->
| Clase | Líneas | Ramas |
|---|---|---|
| McpController | 81,6 % | 55,6 % |
| Crypto | 85,7 % | 100,0 % |
| BillingService | 90,0 % | 65,4 % |
| Totp | 92,0 % | 93,8 % |
| DocumentService | 94,2 % | 62,5 % |
| SessionFilter | 95,0 % | 81,2 % |
| DeadlineCalculator | 97,4 % | 88,0 % |
| Anonymizer | 97,7 % | 75,9 % |
| ConflictService | 98,0 % | 74,5 % |
| Money | 100,0 % | 80,0 % |
| AuthService | 100,0 % | 72,4 % |
| Access | 100,0 % | 87,5 % |
| TenantRunner | 100,0 % | · |
| TenantContext | 100,0 % | · |
| Permissions | 100,0 % | 100,0 % |
| PersonalTokens | 100,0 % | 75,0 % |
| RateLimiter | 100,0 % | 100,0 % |
<!-- fin -->

Por paquete:

<!-- tabla:cobertura -->
| Paquete | Líneas | Ramas |
|---|---|---|
| **Total** | 84,3 % | 66,2 % |
| (raíz) | 66,7 % | · |
| agenda | 85,3 % | 70,6 % |
| ai | 86,0 % | 62,4 % |
| audit | 93,1 % | 78,6 % |
| automation | 96,1 % | 73,0 % |
| billing | 85,6 % | 63,1 % |
| cases | 98,7 % | 79,6 % |
| common | 87,8 % | 69,9 % |
| comms | 87,6 % | 70,5 % |
| crm | 99,5 % | 74,8 % |
| data | 53,7 % | 57,5 % |
| documents | 89,2 % | 67,9 % |
| identity | 96,1 % | 73,0 % |
| integrations | 94,9 % | 62,5 % |
| portal | 77,3 % | 50,0 % |
| reports | 96,9 % | 72,7 % |
| security | 92,0 % | 85,7 % |
| tenant | 91,1 % | 100,0 % |
<!-- fin -->

Todas las clases críticas superan el 80 % de líneas. Lo menos cubierto:

- **`data` (importación, exportación y datos de demostración):** la mayor parte de lo que falta es `DemoData`, que solo se ejecuta al crear la demostración. La cubren las pruebas de navegador, que no suman en esta medida.
- **Ramas:** muchas de las que faltan son combinaciones de campos opcionales. No se ha perseguido el porcentaje por sí mismo.

## Interfaz

<!-- tabla:interfaz -->
| Archivo | Pruebas | Superadas | Fallan |
|---|---|---|---|
| api.test.ts | 8 | 8 | 0 |
| format.test.ts | 6 | 6 | 0 |
| hooks.test.tsx | 4 | 4 | 0 |
| audit.test.tsx | 1 | 1 | 0 |
| money.test.tsx | 1 | 1 | 0 |
| form.test.tsx | 5 | 5 | 0 |
| **Total** | 25 | 25 | 0 |

Ejecutado el 30/12/2026 02:16.
<!-- fin -->

## Extremo a extremo

Microsoft Edge contra la aplicación completa con los datos de demostración.

<!-- tabla:e2e -->
| Prueba | Archivo | Resultado | Segundos |
|---|---|---|---|
| acceso, segundo factor y recuperación a 1920×1080 | access.spec.ts | SUPERADA | 3,9 |
| acceso, segundo factor y recuperación a 1366×768 | access.spec.ts | SUPERADA | 3,9 |
| acceso, segundo factor y recuperación a 768×1024 | access.spec.ts | SUPERADA | 3,2 |
| acceso, segundo factor y recuperación a 390×844 | access.spec.ts | SUPERADA | 3,5 |
| paneles laterales legibles a 1920×1080 | drawers.spec.ts | SUPERADA | 5,4 |
| paneles laterales legibles a 1366×768 | drawers.spec.ts | SUPERADA | 5,4 |
| paneles laterales legibles a 768×1024 | drawers.spec.ts | SUPERADA | 3,5 |
| paneles laterales legibles a 390×844 | drawers.spec.ts | SUPERADA | 4,1 |
| Recorrido de 27 pasos, del acceso al historial | journey.spec.ts | SUPERADA | 22,0 |
| Potencial cliente: alta, seguimiento y conversión | modules.spec.ts | SUPERADA | 1,7 |
| Importación: relaciona, comprueba, confirma y deshace | modules.spec.ts | SUPERADA | 1,9 |
| Automatización propia: se crea, actúa y queda en el historial | modules.spec.ts | SUPERADA | 2,2 |
| Invitación, activación, segundo factor y desactivación | modules.spec.ts | SUPERADA | 7,1 |
| Provisión de fondos: se cobra, se aplica y no supera el saldo | modules.spec.ts | SUPERADA | 2,1 |
| Notificación judicial: se importa, se lee y nada se crea hasta confirmar | modules.spec.ts | SUPERADA | 2,0 |
| Conexión MCP: consulta con permisos, propone escrituras y se revoca | modules.spec.ts | SUPERADA | 3,1 |
| Papelera: enviar, recuperar y borrar solo con confirmación escrita | modules.spec.ts | SUPERADA | 1,6 |
| Buscador, cambio de despacho y configuración | modules.spec.ts | SUPERADA | 3,2 |
| Comunicaciones: borrador, revisión y envío; nada sale solo | modules.spec.ts | SUPERADA | 1,4 |
| El testigo CSRF no cambia entre peticiones y las escrituras simultáneas no fallan | modules.spec.ts | SUPERADA | 0,3 |
| Seudonimización reversible con el expediente | modules.spec.ts | SUPERADA | 0,9 |
| Borrador: se prepara, se corrige, se aprueba y se exporta | modules.spec.ts | SUPERADA | 1,8 |
| Conciliación y factura rectificativa | modules.spec.ts | SUPERADA | 2,4 |
| Buscador por tipo, ficha completa del cliente, filtros de mensajes y rentabilidad | modules.spec.ts | SUPERADA | 3,1 |
| 1. Cliente: valida, guarda, detecta duplicados, se edita y queda en el historial | scenarios.spec.ts | SUPERADA | 3,8 |
| 2. Expediente con parte contraria que ya es cliente: exige decidir el conflicto | scenarios.spec.ts | SUPERADA | 2,3 |
| Conflicto desde un potencial cliente que ya fue parte contraria: no se acepta solo | scenarios.spec.ts | SUPERADA | 1,9 |
| 3. Documentos: subir, leer, versionar, compartir y descargar | scenarios.spec.ts | SUPERADA | 2,3 |
| 4. Plazo calculado con regla, trazado, confirmado y visible en la agenda | scenarios.spec.ts | SUPERADA | 2,6 |
| 5. Presupuesto, factura y cobros parciales | scenarios.spec.ts | SUPERADA | 2,3 |
| 6. Asistente: responde con fuentes, propone y no ejecuta sin confirmación | scenarios.spec.ts | SUPERADA | 1,3 |
| 7. Portal: el cliente solo ve lo suyo, escribe y el despacho lo recibe | scenarios.spec.ts | SUPERADA | 2,3 |
| 8. Un despacho no puede ver nada de otro | scenarios.spec.ts | SUPERADA | 1,0 |
| Recorrido completo de la demostración como abogado | scenarios.spec.ts | SUPERADA | 13,1 |
| pantallas del despacho en escritorio, parte 1 | screens.spec.ts | SUPERADA | 26,9 |
| pantallas del despacho en escritorio, parte 2 | screens.spec.ts | SUPERADA | 26,8 |
| pantallas del despacho en escritorio, parte 3 | screens.spec.ts | SUPERADA | 27,6 |
| portal del cliente en escritorio | screens.spec.ts | SUPERADA | 7,7 |
| pantallas del despacho en portátil, parte 1 | screens.spec.ts | SUPERADA | 18,2 |
| pantallas del despacho en portátil, parte 2 | screens.spec.ts | SUPERADA | 18,3 |
| pantallas del despacho en portátil, parte 3 | screens.spec.ts | SUPERADA | 18,1 |
| portal del cliente en portátil | screens.spec.ts | SUPERADA | 5,6 |
| pantallas del despacho en tableta, parte 1 | screens.spec.ts | SUPERADA | 18,2 |
| pantallas del despacho en tableta, parte 2 | screens.spec.ts | SUPERADA | 18,2 |
| pantallas del despacho en tableta, parte 3 | screens.spec.ts | SUPERADA | 18,2 |
| portal del cliente en tableta | screens.spec.ts | SUPERADA | 5,5 |
| pantallas del despacho en móvil, parte 1 | screens.spec.ts | SUPERADA | 24,7 |
| pantallas del despacho en móvil, parte 2 | screens.spec.ts | SUPERADA | 24,8 |
| pantallas del despacho en móvil, parte 3 | screens.spec.ts | SUPERADA | 24,9 |
| portal del cliente en móvil | screens.spec.ts | SUPERADA | 7,3 |

**50 de 50 superadas**, 0 fallan, 0 inestables. Ejecutado el 30/12/2026 02:40.
<!-- fin -->

## Contrato, estilo y tipos

| Comprobación | Resultado |
|---|---|
| Compilación del servidor | Sin errores ni avisos |
| TypeScript y compilación de producción de la interfaz | Sin errores |
| Oxlint | 0 errores y 14 avisos, revisados uno a uno [abajo](#avisos-de-oxlint). Eran 18: uno escondía un fallo real y otros tres se corrigieron con él. La versión anterior de este informe decía 4 porque solo contaba una regla |
| Contrato | 100 respuestas reales comparadas con su tipo de TypeScript, sin diferencias. Otras 7 consultas no se comparan: les falta un dato de ejemplo |

### Avisos de Oxlint

No se ha desactivado ninguna regla. Los que quedan:

| Regla | Avisos | Por qué se mantienen |
|---|---|---|
| Dependencias de más en un efecto | 4 | El efecto debe repetirse al cambiar de pantalla o llegar un mensaje, y así está escrito |
| Cambiar el estado dentro de un efecto | 6 | Igualan la pantalla con datos que llegan de fuera. Comprobado que no pisan lo que la persona ha escrito |
| Leer la fecha actual al dibujar | 2 | Es la fecha de hoy del panel y la hora propuesta en una cita |
| Cambiar el estado tras actualizar | 1 | La pantalla de error se retira al navegar, con una condición que evita el bucle |
| `iframe` sin aislar | 1 | Aislarlo desactiva el visor de PDF del navegador. El servidor solo muestra ahí PDF, imágenes y texto plano |

## PostgreSQL externo y paquete final

Pruebas sobre el `.jar` con la interfaz dentro, construido con las órdenes del README desde una copia limpia:

| Comprobación | Resultado |
|---|---|
| Base vacía, propietario sin superusuario: migrar y arrancar | Correcto |
| [smoke.py](../tools/smoke.py): acceso, permisos, cliente, expediente, documentos, búsqueda, asistente y doce altas a la vez | 14 de 14 |
| Reiniciar la base y la aplicación | El expediente y su documento siguen, idénticos |
| Base caída | Lo que depende de ella responde 503. El proceso sigue vivo y se recupera solo |
| Copia, daño y restauración | [Informe de copias](BACKUP_RESTORE_REPORT.md) |

Tras el estrés con hasta 2.000 personas y cortes de servicios, ningún dato confirmado se perdió ([STRESS_REPORT](STRESS_REPORT.md)). Dentro de contenedores se superan las 49 pruebas de navegador, con correo real por SMTP, y las 14 de `smoke.py` ([informe de Docker](DOCKER_REPORT.md)).

El aislamiento, la concurrencia y los vectores están en [DATABASE](DATABASE.md#postgresql-externo).

## Migraciones

- **Desde cero:** V1 a V6 se aplican en cada ejecución de las pruebas del servidor, sobre una base vacía.
- **Paso a paso:** sobre un PostgreSQL 17.12 externo, V1 a V6 de una en una, con 1.500 clientes cargados tras V2. Su contenido es idéntico después de cada paso.
- **Como actualización:** V6 se aplicó sobre la base que quedó tras la carga del 28 de diciembre, con V5 y 8.639 actuaciones añadidas. No se perdió ningún registro y las 20 reglas quedaron enlazadas con sus 32 preceptos.
- Ninguna migración aplicada se ha reescrito.

## Errores que encontraron las pruebas

Los de seguridad están en [SECURITY_REPORT.md](SECURITY_REPORT.md#vulnerabilidades-encontradas-y-corregidas) y los visuales en [UI_REVIEW.md](UI_REVIEW.md#problemas-encontrados-y-corregidos). Los demás:

| Problema | Efecto | Prueba que lo vigila |
|---|---|---|
| El lector no reconocía plazos escritos en mayúsculas con tilde («VEINTE DÍAS») | Una sentencia escrita así no proponía plazo | `LegalReaderTest` |
| Tampoco los números nueve, once, doce y noventa | Igual que el anterior | `LegalReaderTest` |
| Entrar mientras se emitía una factura podía cancelar una de las dos operaciones | Error 500 | `BillingIT` |
| Las automatizaciones podían asignar tareas a alguien de baja | Tareas que nadie veía | `AutomationsIT` |
| Cuatro tipos de la interfaz no coincidían con la respuesta real. Uno dejaba en blanco el detalle del plazo | Pantalla vacía | `npm run contract` y `drawers.spec.ts` |
| La interfaz pedía la lista de personal sin sesión | Un 401 inútil en cada acceso | `access.spec.ts` |
| Al preparar una factura, las horas desmarcadas se volvían a marcar si la lista se actualizaba, por ejemplo al volver a la ventana | Se podía facturar algo descartado | `money.test.tsx` |
| Con la base de datos caída, la aplicación respondía 500 y se daba por disponible | Un balanceador le seguiría enviando tráfico | `SessionFilterTest` |
| Un fallo del correo al invitar daba un error 500 | Error sin explicación | `ExternalServicesIT` |
| Un S3 caído daba un error 500, y uno sin depósito configurado no se detectaba al arrancar | Igual que el anterior | `ExternalServicesIT` |
| La búsqueda del asistente se volvía muy lenta a partir de la décima vez. Lo introdujo una mejora de esta misma fase | Respuestas de más de un segundo con uso normal | `AssistantIT` ([historia](PERFORMANCE_REPORT.md#latencia-del-asistente)) |
| Si el correo fallaba en el primer arranque real, el administrador nunca recibía su activación | Nadie podía entrar en una instalación nueva | `ExternalServicesIT` |
| En Docker, el buscador tardaba 800 ms porque PostgreSQL compilaba cada consulta | Búsquedas lentas solo en producción | `IsolationIT` ([historia](STRESS_REPORT.md)) |
| Sin IA, el asistente no sabía contestar a cinco preguntas habituales, como «¿Qué expedientes tengo pendientes?» | Decía que no había nada, y sí lo había | `AssistantIT` y `tools/evaluar_ia.py` |
| La pantalla de notificaciones enseñaba códigos internos, como `DILIGENCIA_ORDENACION` | Texto incomprensible | `screens.spec.ts` |
| El arranque local se daba por listo antes de cargar la demostración | Pruebas que fallaban por falta de datos | `backend/wait.sh` espera al estado de disponibilidad |

Las propias pruebas tuvieron fallos al ejecutarlas contra Docker: tres daban por hecho que el enlace de activación se ve en pantalla, cosa que solo ocurre en modo demostración; una daba por hecho que no se enviaba correo; y dos fallaban al repetirse o si el equipo iba lento. Se corrigieron las pruebas, sin relajar lo que comprueban. Ahora leen el correo recibido si se define `MAILPIT_URL`.

## Lo que no se ha probado

- Las API de Anthropic y OpenAI, WhatsApp y un proveedor de correo de verdad: no hay credenciales. Sus adaptadores se prueban contra servidores locales que imitan su protocolo.
- Docker en un servidor Linux con dominio y certificado públicos ([detalle](DOCKER_REPORT.md)).
- Los guiones de copia fuera de Docker.
- Navegadores distintos de Edge (Chromium), lectores de pantalla y teléfonos reales.
- Una prueba de intrusión externa.
