# Informe de seguridad

Revisión del 28 y 29 de diciembre de 2026 hecha por quien ha desarrollado el proyecto, con herramientas automáticas, lectura del código y pruebas propias. **No sustituye a una prueba de intrusión externa.** Que una herramienta no encuentre nada no significa que no haya vulnerabilidades.

## Resumen

| Comprobación | Resultado |
|---|---|
| Vulnerabilidades conocidas pendientes, de cualquier gravedad | Ninguna. Se corrigieron dieciocho, tres de gravedad alta |
| Fugas entre despachos en las pruebas ejecutadas | Ninguna |
| Dependencias de Java (OSV, 201) | Ningún aviso |
| Dependencias de npm (`npm audit`) | Ningún aviso |
| SpotBugs con FindSecBugs | 176 alertas, 24 de seguridad. Ninguna pendiente de clasificar |
| Credenciales en los archivos del proyecto | Ninguna real. Solo las contraseñas ficticias de demostración y de pruebas |

Los riesgos aceptados y lo que no se ha podido probar están [al final](#riesgos-que-quedan).

## Vulnerabilidades encontradas y corregidas

Gravedad estimada por el efecto en un despacho real. «Prueba» es la que falla si el problema vuelve.

| # | Gravedad | Problema | Corrección | Prueba |
|---|---|---|---|---|
| 1 | Alta | Repetir el inicio de sesión con la contraseña ponía a cero el contador de fallos. Quien la conociera podía probar códigos del segundo factor sin bloqueo | Los fallos del segundo factor cuentan para el bloqueo y solo completar la entrada lo reinicia. [AuthService](../backend/src/main/java/es/folio/identity/AuthService.java) | `RealServerIT`: activación, verificación y fuerza bruta |
| 2 | Alta | Invitar a alguien que ya tenía cuenta en otro despacho entregaba un enlace para fijar su contraseña | Solo se genera el enlace si la cuenta no tiene contraseña | `AccountsIT`: invitación de otro despacho |
| 3 | Alta | Una comprobación de conflictos hecha con otro papel, o apartando a un cliente, servía para dar de alta sin aviso | Se repite la búsqueda en el alta y se rechaza si aparece algo no revisado. [ConflictService](../backend/src/main/java/es/folio/crm/ConflictService.java) | `CrmAndCasesIT`: comprobación sesgada |
| 4 | Media | Sin sesión se podía enviar un cuerpo enorme a `/mcp`, a los avisos de WhatsApp o al acceso y agotar la memoria | Tope de 2 MB antes de identificar a nadie. [BodyLimitFilter](../backend/src/main/java/es/folio/security/BodyLimitFilter.java) | `RealServerIT`: cuerpos enormes |
| 5 | Media | Dos expresiones regulares tardaban un tiempo cuadrático con textos hostiles. La corrección no cubrió todas: véase el 9 | Reescritas y acotadas | `SecurityIT`: textos hostiles |
| 6 | Media | La biblioteca OpenTelemetry que llegaba como dependencia indirecta tenía el aviso GHSA-ccrj-gw8r-854m | Fijada la versión corregida, 1.67.0 | `tools/osv.py` |
| 7 | Media | Una regla automática admitía como responsable a una persona de otro despacho | Se valida al guardar. [AutomationController](../backend/src/main/java/es/folio/automation/AutomationController.java) | `AutomationsIT` |
| 8 | Baja | Sin tope de gasto ni de tiempo total con un proveedor de IA | Tope diario por despacho, tiempos límite y reintentos acotados. [AiService](../backend/src/main/java/es/folio/ai/AiService.java) | `ProvidersIT` |
| 9 | Media | Tres expresiones regulares del lector de documentos tardaban más de 8 segundos (medición cortada ahí) con un texto preparado de 200.000 caracteres. Un documento de la parte contraria podía dejar ocupado el servidor | Reescritas con longitudes acotadas y extracción de frases con tope. [LegalReader](../backend/src/main/java/es/folio/ai/LegalReader.java) | `HostileTextTest`: 25 textos hostiles contra todos los patrones, en 3 s |
| 10 | Media | La seudonimización no reconocía los tratamientos en minúscula («don», «doña», «señora»), así que esos nombres salían hacia el proveedor de IA | Se admiten todas las variantes. [Anonymizer](../backend/src/main/java/es/folio/ai/Anonymizer.java) | `ProvidersIT`: cada clase de dato |
| 11 | Media | Iniciar sesión mientras se emitía una factura del mismo despacho podía bloquear las dos operaciones: PostgreSQL cancelaba una y la persona veía un error 500 | Los bloqueos ya no chocan con las claves foráneas (`for no key update`). Si aun así hubiera un cruce, se responde 409 para repetir | `BillingIT`: entrar mientras se emiten facturas. Falla sin la corrección |
| 12 | Baja | Un carácter nulo en un texto provocaba un error interno | Se rechaza como dato no válido | `SecurityIT`: textos nulos |
| 13 | Media | Con el servidor de correo caído, pedir una contraseña nueva respondía con error solo si la cuenta existía. Y con él en marcha, tardaba más. Ambas cosas permitían averiguar quién tiene cuenta | El correo sale en segundo plano y la respuesta es siempre la misma. [AuthService](../backend/src/main/java/es/folio/identity/AuthService.java) | `ExternalServicesIT`: recuperar la clave con el correo caído |
| 14 | Media | Si el servidor de correo no ofrecía cifrado, los mensajes y la contraseña del buzón se enviaban en claro | STARTTLS es obligatorio salvo que se desactive a propósito (`SMTP_STARTTLS`) | Revisión de la configuración |
| 15 | Media | En Docker, el papel que migra la base era superusuario de PostgreSQL y la aplicación conocía su contraseña. Quien tomara el control de la aplicación podría saltarse el aislamiento | Dos papeles sin privilegios. El superusuario se queda sin contraseña. [init-db.sh](../deploy/init-db.sh) | Consulta de papeles e intento de acceso por red, rechazado |
| 16 | Media | Detrás de un proxy, con el modo que recomendaba el README, la cabecera `Forwarded` permitía falsear la IP. Eso saltaba los límites de intentos por IP y falseaba el registro de accesos | Modo `native`, que la ignora, y Caddy la retira. [docker-compose.tls.yml](../deploy/docker-compose.tls.yml) | Accesos con cabeceras falsas a través del proxy, con cada medida por separado |
| 17 | Media | Los borradores con IA para la parte contraria, el juzgado o el cliente recibían también notas internas, tareas y documentos restringidos, y podían acabar en el texto | Solo se usa lo que puede salir del despacho. [CaseFacts](../backend/src/main/java/es/folio/ai/CaseFacts.java) | `AssistantIT`: borradores hacia fuera |
| 18 | Baja | La propuesta de la IA no enseñaba todos los datos que se iban a guardar, y un modelo podía añadir alguno | La propuesta los muestra todos. [ToolRegistry](../backend/src/main/java/es/folio/ai/ToolRegistry.java) | Prueba con un modelo real |

## Alertas de las herramientas

SpotBugs, con esfuerzo máximo, da 176 alertas sobre el código final. No se ha desactivado ninguna regla.

| Clasificación | Alertas |
|---|---|
| Real, ya corregida; la alerta sigue saliendo | 6 (`ENTITY_LEAK` y `REDOS`) |
| Riesgo aceptado | 1 (`UNENCRYPTED_SOCKET`) |
| Falso positivo | 20 |
| No aplicable | 149 |
| Pendiente | 0 |

Las 24 de seguridad:

| Alerta | Clasificación | Motivo |
|---|---|---|
| `COMMAND_INJECTION` en el OCR (2) | No aplicable | La orden viene de la configuración del servidor. Los argumentos se pasan en lista, sin intérprete, y el archivo tiene un nombre generado |
| `REDOS` (2) | Confirmada y corregida en parte | La alerta señalaba dos patrones inocuos, pero al medir todos aparecieron tres vulnerables (problema 9). Los que quedan tienen longitud acotada |
| `SPRING_CSRF_PROTECTION_DISABLED` (1) | No aplicable | Solo en `/mcp`, los avisos firmados y el puerto de gestión, que no usan la cookie de sesión |
| `SPRING_CSRF_UNRESTRICTED_REQUEST_MAPPING` en `/mcp` (1) | No aplicable | Exige un token personal en la cabecera, no una cookie. Todo lo que no es `POST` recibe 405 |
| `UNENCRYPTED_SOCKET` (1) | Riesgo aceptado | ClamAV no ofrece TLS. Debe estar en la misma red privada que la aplicación |
| `XSS_SERVLET` (3) | Falso positivo | La respuesta es JSON escrito con el serializador, con tipo de contenido fijo y `nosniff` |
| `POTENTIAL_XML_INJECTION` (10) | Falso positivo | El texto se escapa antes de escribirse en el documento |
| `ENTITY_LEAK` (4) | Confirmada, leve y corregida | Las fichas de cliente devuelven la entidad e incluían el identificador del despacho y los datos de borrado. Ya no salen (`SecurityIT`). Un campo nuevo sensible debe marcarse o pasar por un DTO |

Las demás:

| Alerta | Clasificación | Motivo |
|---|---|---|
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2` (131) | No aplicable | Colaboradores inyectados y registros internos, no datos expuestos a terceros. Clasificadas por tipo, no una a una |
| `VA_FORMAT_STRING_USES_NEWLINE` (9) | No aplicable | Textos de varias líneas para consultas y respuestas, que deben llevar siempre el mismo salto de línea |
| `NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE` (5) | Falso positivo | Tres repiten una llamada ya comprobada en la misma línea. En las dos de `StorageConfig`, la ruta siempre tiene carpeta superior |
| `CT_CONSTRUCTOR_THROW` (2) | No aplicable | `Crypto` y `Mailer` impiden arrancar con una configuración incompleta. Es lo que se busca |
| `SE_NO_SERIALVERSIONID` (1) | No aplicable | El objeto de sesión no se guarda serializado |
| `IM_BAD_CHECK_FOR_ODD` (1) | Falso positivo | El índice del bucle va de 1 a 7: nunca es negativo |
| `DLS_DEAD_LOCAL_STORE`, `URF_UNREAD_FIELD` (2) | No aplicable | Restos sin efecto en los datos de demostración |
| `RV_RETURN_VALUE_IGNORED_NO_SIDE_EFFECT` (1) | Falso positivo | La llamada configura el generador de PDF |

## Control de acceso

- **Sin sesión:** todas las rutas de `/api` salvo seis públicas responden 401.
- **Cliente del portal:** todas las rutas del despacho responden 403.
- **Papeles:** cada papel se prueba contra todas las rutas cuyo permiso no tiene.
- **Persona dada de baja:** todas las rutas responden 401, los datos no cambian y no puede volver a entrar.
- **Otro despacho:** cada ruta con identificador se ataca con identificadores reales de otro despacho. Ninguna lectura los entrega y la huella de todas sus tablas no cambia.

| Medida (`MatrixIT`) | Valor |
|---|---|
| Rutas recorridas | 243 |
| Con identificador, atacadas con datos de otro despacho | 120 |
| Lecturas en las que se comprueba además que el dueño sí recibe el dato | 24 |
| Intentos sin permiso, con tres papeles | 4.099, todos respondidos con 403 |

En las demás lecturas con identificador no hay control positivo: se comprueba que el atacante no obtiene nada, pero no que el dueño lo obtendría con los mismos datos de prueba.

Las barreras y su motivo están en [ARCHITECTURE.md](ARCHITECTURE.md#aislamiento-entre-despachos).

## Entradas maliciosas

| Ataque | Resultado |
|---|---|
| Inyección SQL en búsquedas, filtros y orden | Parámetros siempre enlazados; el orden sale de una lista cerrada |
| HTML y guiones en nombres y textos | React los muestra como texto; la política de contenido impide ejecutar guiones ajenos |
| Rutas en nombres de archivo y saltos de línea | El nombre se limpia y el almacenamiento usa claves generadas |
| Archivos disfrazados | Se comprueba el contenido, no la extensión |
| Campos no admitidos en una petición | Se ignoran: los DTO no los declaran |
| Órdenes ocultas en un documento para la IA | No puede ejecutar nada: toda escritura es una propuesta que confirma una persona |
| Peticiones a direcciones internas (SSRF) | Ninguna función acepta una dirección escrita por el usuario. Las de los proveedores vienen de la configuración del servidor |

## OWASP ZAP

Ataque automático el 30 de diciembre de 2026 contra los contenedores, con datos de demostración:

| Pasada | Alcance | Fallos | Avisos | Superadas |
|---|---|---|---|---|
| Rastreo sin sesión | La interfaz | 0 | 7 | 61 |
| Ataque con sesión de administrador | 221 operaciones de la API, con identificadores reales | 0 | 3 | 118 |

**Corregido gracias a ZAP:** una subida mal formada o un parámetro sin nombre acababan en error 500 y ahora son 400; el contrato OpenAPI mezclaba los cuerpos de varias rutas; faltaban las cabeceras que impiden que otra web cargue los recursos de Folio.

| Aviso que queda | Clasificación |
|---|---|
| Inyección SQL al crear un área | Falso positivo. El texto del ataque quedó guardado tal cual, como nombre del área: se trató como dato |
| Cookie `XSRF-TOKEN` sin `HttpOnly` | Necesario: la interfaz la lee para enviarla de vuelta. La de sesión sí es `HttpOnly` |
| `unsafe-inline` en los estilos | Riesgo aceptado. Los guiones sí están limitados a los propios |
| Direcciones IP en el registro de accesos | Es su función, y solo lo ve la administración |
| Los demás | Informativos: caché, tipo de contenido y uso de JavaScript |

La primera pasada no valió: ZAP cerró su propia sesión y atacó sin permiso. Se repitió sin esa ruta. **No se atacaron** el acceso, los usuarios, los papeles, la papelera, los avisos de WhatsApp ni MCP; esos los cubren `RealServerIT` y `MatrixIT`. No sustituye a una prueba de intrusión hecha por una persona.

## Datos sensibles

- **Cifrado con AES-256-GCM:** documentos, secretos del segundo factor, credenciales de integraciones y correspondencias de seudónimos. Un contenido alterado o una clave ajena se detectan y se rechazan.
- **Huellas:** contraseñas con BCrypt, sesiones y tokens con resumen criptográfico. Ninguno se puede recuperar de la base de datos.
- **Registros del servidor:** solo clases, identificadores y referencias. Los errores inesperados devuelven una referencia de ocho caracteres, sin detalle interno.
- **Proveedores de IA:** seudonimización activa por defecto. No es infalible: un nombre que nadie ha registrado y no sigue un patrón puede pasar.

## Riesgos que quedan

| Riesgo | Situación |
|---|---|
| Sin prueba de intrusión externa | Pendiente antes de usar datos reales |
| 66 avisos distintos en paquetes de Ubuntu dentro de la imagen, ninguno crítico ni alto y todos sin arreglo publicado | [Trivy](DOCKER_REPORT.md#análisis-con-trivy-0770). Reconstruir la imagen a menudo |
| Avisos en las imágenes de PostgreSQL, ClamAV y Caddy, sin versión nueva que los corrija | [Recuento](DOCKER_REPORT.md#imágenes-de-terceros). Vigilar sobre todo Caddy, que da a Internet |
| La clave de cifrado no se puede rotar | Cambiarla exige volver a cifrar. No hay herramienta para hacerlo |
| El límite de peticiones vive en memoria | Con varias réplicas, cada una cuenta por su lado |
| Sin antivirus configurado, los archivos se admiten marcados como «no analizado» | Configure `CLAMAV_HOST`. Probado con ClamAV 1.5.5 en Docker. Con él configurado, si no responde no se guarda nada |
| Quien falla cinco veces el acceso de otra persona la bloquea 15 minutos | Es el coste de frenar la fuerza bruta |
| Las respuestas a permisos insuficientes pueden ser 422 en lugar de 403 si la petición está incompleta | No revela datos ni ejecuta nada |
