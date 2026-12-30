# Informe por fases

Auditoría y cierre del 28 y 29 de diciembre de 2026. Los resultados numéricos están en [TEST_REPORT](../TEST_REPORT.md) y [PERFORMANCE_REPORT](../PERFORMANCE_REPORT.md); aquí se resume qué se hizo en cada fase. El repositorio no tiene ningún commit: «archivos» se refiere a lo cambiado en esta revisión.

## Fase 0. Estado de partida

- **Revisado:** estructura, dependencias, migraciones, guiones, procesos en marcha y resultados anteriores.
- **Problema:** varios resultados anteriores eran previos a los últimos cambios del código, así que no servían como prueba. Se repitieron todos.
- **Archivos:** [PROJECT_AUDIT](../PROJECT_AUDIT.md).
- **Estado:** COMPLETADO. **Sigue:** fase 1.

## Fase 1. API y servidor

- **Revisado:** 243 rutas, permisos, transacciones, validación, errores y formatos de respuesta.
- **Correcto:** ninguna lectura modifica datos. Las escrituras con más de una operación son transaccionales. Los errores no enseñan detalles internos.
- **Problemas corregidos:** la ficha de cliente incluía el identificador interno del despacho; los cambios de la auditoría se veían como JSON en la pantalla; cerrar un expediente no avisaba de lo que quedaba abierto.
- **Archivos:** `BaseEntity`, `audit.tsx`, `CaseService`, `CaseController`. Nuevo: `frontend/e2e/contract.mjs`, que compara las respuestas reales con los tipos de la interfaz.
- **Riesgo:** varios controladores escriben SQL sencillo sin pasar por un servicio. Funciona y está probado, pero mezcla responsabilidades.
- **Pruebas y resultado:** la compilación termina sin errores ni avisos y el contrato no encuentra diferencias. Al compararlo aparecieron cuatro tipos equivocados, ya corregidos; uno dejaba en blanco el detalle de un plazo. **Estado:** COMPLETADO.
- **Sigue:** fase 2.

## Fase 2. Base de datos y aislamiento

- **Revisado:** las 72 tablas, claves, índices, políticas RLS, roles y contexto de cada conexión.
- **Correcto:** la aplicación entra con un rol que no es superusuario, no tiene `BYPASSRLS` ni es propietario de las tablas, así que `FORCE ROW LEVEL SECURITY` no hace falta. Los registros comunes no abren los privados.
- **Archivos nuevos:** `V6__legal_texts.sql`, `IsolationIT`, `MatrixIT`. No se ha tocado ninguna migración aplicada.
- **Pruebas y resultado:** `IsolationIT` y `MatrixIT` superadas: ningún dato de otro despacho por API, SQL directo, IA ni MCP. La comprobación tras la carga no encuentra filas huérfanas ni referencias cruzadas. Se corrigió un interbloqueo entre el acceso y la emisión de facturas. **Estado:** COMPLETADO.
- **Sigue:** fase 3.

## Fase 3. Pruebas y cobertura

- **Hecho:** repetidas todas las pruebas del servidor; añadidas las del ciclo de vida del expediente, cifrado, permisos por papel y ataques entre despachos. La interfaz no tenía pruebas unitarias ni linter: ahora tiene ambos. No se ha eliminado ninguna prueba.
- **Archivos nuevos:** `CaseFileIT`, `CryptoTest`, `MatrixIT`, `AutomationsIT`, pruebas de `frontend/src` y `.oxlintrc.json`.
- **Limitación:** la clave de cifrado no se puede rotar.
- **Pruebas y resultado:** 160 pruebas de servidor superadas de 160 y 83,2 % de líneas cubiertas; todas las clases críticas pasan del 80 %. 24 de interfaz superadas de 24. **Estado:** COMPLETADO.
- **Sigue:** fase 4.

## Fase 4. Acceso, CSRF y segundo factor

- **Hecho:** `RealServerIT` prueba el servidor web real, con sockets y cookies, sin simuladores.
- **Problema corregido, grave:** repetir la contraseña ponía a cero los intentos del segundo factor, que quedaba expuesto a fuerza bruta.
- **Archivos:** `AuthService`, `BodyLimitFilter`.
- **Pruebas y resultado:** superadas `RealServerIT`, `AccessIT` y `AccountsIT`. Quien está de baja no alcanza ninguna ruta. **Estado:** COMPLETADO.
- **Sigue:** fase 5.

## Fase 5. Seguridad

- **Hecho:** dependencias, análisis estático, entradas hostiles, control de acceso completo y clasificación de cada alerta en [SECURITY_REPORT](../SECURITY_REPORT.md).
- **Problemas corregidos:** doce, tres de gravedad alta.
- **Pruebas y resultado:** sin avisos en 201 dependencias de Java ni en las de npm; 176 alertas de SpotBugs, con las 24 de seguridad clasificadas; 243 rutas recorridas y 4.099 intentos sin permiso, todos rechazados. **Estado:** COMPLETADO CON LIMITACIONES.
- **Riesgo:** sin prueba de intrusión externa.
- **Sigue:** fase 6.

## Fase 6. Carga

- **Hecho:** los siete perfiles, uno tras otro y sin otra carga en el equipo.
- **Corregido en la propia medición:** la comparativa de V5 atribuía a la segunda medición un arreglo de la agenda que todavía no tenía.
- **Pruebas y resultado:** el P95 queda entre 56 y 88 ms en los perfiles A a F, con 6 rechazos de cuota en C, un 0,98 % en D y ningún error en A, B, E y F. G, que mide la cuota del asistente, funciona como debe, pero su P95 es de 562 ms, por encima del objetivo. Todo en [PERFORMANCE_REPORT](../PERFORMANCE_REPORT.md). **Estado:** COMPLETADO CON LIMITACIONES.
- **Limitación:** el generador y la aplicación comparten equipo.
- **Sigue:** fase 7.

## Fase 7. Inteligencia artificial

- **Problemas corregidos:** los vectores locales se guardaban con el nombre del modelo externo; no había tiempos límite ni reintentos; un fallo del servicio de vectores impedía leer documentos; los errores no se registraban; no había tope de gasto; una respuesta vacía se mostraba en blanco.
- **Archivos:** `OpenAiClient` (nuevo), `OpenAiProvider`, `Embeddings`, `Retriever`, `AiService`, `DocumentProcessor`. Detalle en [AI](../AI.md).
- **Pruebas y resultado:** respuestas correctas, vacías, errores 429 y 500, tiempo agotado, reintentos, tope de gasto y fallo de vectores, comprobados en `ProvidersIT` contra un servidor simulado. También la seudonimización de cada clase de dato y los documentos maliciosos. **Estado:** COMPLETADO CON LIMITACIONES.
- **Limitaciones:** no se ha llamado a ningún proveedor real. Una consulta en curso no se puede cancelar.
- **Sigue:** fase 8.

## Fase 8. Plazos, festivos y facturación

- **Hecho:** 32 preceptos descargados del BOE y guardados con su texto literal, vigencia y fecha de consulta; 20 reglas y los festivos de 2026 y 2027 de 19 territorios contrastados sin diferencias. Aplazamiento de VeriFactu comprobado en el BOE y en la AEAT. Detalle en [LEGAL_COMPLIANCE_REPORT](../LEGAL_COMPLIANCE_REPORT.md).
- **Pruebas y resultado:** `LegalIT`, `DeadlineCalculatorTest` y `LegalReaderTest` superadas. El 29 de diciembre se repitió la comparación con el BOE: 32 preceptos y 454 festivos, sin diferencias. **Estado:** COMPLETADO CON LIMITACIONES.
- **Limitaciones:** faltan la fiesta del Valle de Arán y las fiestas locales de cada municipio, que añade el despacho. Folio no cumple VeriFactu.
- **Sigue:** fase 9.

## Fase 9. Interfaz

- **Pruebas y resultado:** todas las pantallas comprobadas en cuatro tamaños, sin desbordes ni errores de consola. Siete defectos visuales corregidos ([UI_REVIEW](../UI_REVIEW.md)). **Estado:** COMPLETADO.
- **Sigue:** fase 10.

## Fase 10. Extremo a extremo

- **Hecho:** los diez escenarios pedidos, más pruebas de cada módulo y el recorrido completo de la demostración.
- **Pruebas y resultado:** 49 de 49 pruebas de navegador superadas, incluido el recorrido de 27 pasos ([E2E_REPORT](../E2E_REPORT.md)). **Estado:** COMPLETADO.
- **Sigue:** fase 11.

## Fase 11. Automatizaciones e integraciones

- **Problema corregido:** una regla admitía como responsable a alguien de otro despacho.
- **Pruebas y resultado:** `AutomationsIT` superada: responsable del mismo y de otro despacho, personas de baja, reglas apagadas, ejecuciones repetidas y fallos. **Estado:** COMPLETADO; las integraciones externas, PENDIENTES de probar con credenciales.
- **Integraciones:** su estado real, una a una, en [RELEASE_CHECKLIST](../RELEASE_CHECKLIST.md#integraciones).
- **Sigue:** fase 12.

## Fase 12. Datos de demostración

- **Hay:** tres despachos, todos los papeles, expedientes de varias jurisdicciones, conflictos, plazos, facturas, cobros y comunicaciones, todos inventados.
- **Resultado:** se crean desde cero en unos dos segundos y las pruebas de navegador los usan enteros. **Estado:** COMPLETADO.
- **Sigue:** fase 13.

## Fase 13. Documentación

- **Nuevos:** PERFORMANCE_REPORT, SECURITY_REPORT, LEGAL_COMPLIANCE_REPORT, UI_REVIEW, E2E_REPORT, RELEASE_CHECKLIST, DEMO, CAMBIOS y este informe. El resto, actualizado.
- **Estado:** COMPLETADO.
- **Sigue:** fase 14.

## Fase 14. Despliegue

- **Revisado:** `Dockerfile`, `docker-compose.yml`, guiones y `.env.example`. La sintaxis es correcta y todas las variables que usan existen.
- **Resultado:** una copia limpia de los archivos se instala, compila y arranca con las órdenes del README. El paquete `.jar` arranca contra un PostgreSQL vacío con dos roles, aplica las seis migraciones y permite entrar.
- **Limitación:** Docker no está instalado. No se ha construido la imagen ni arrancado el entorno.
- **Estado:** COMPLETADO CON LIMITACIONES. **Sigue:** fase 15.

## Fase 15. Comprobación final

- **Pruebas sobre el código final:** 160 de servidor, 24 de interfaz y 49 de navegador. Todas superadas, ninguna omitida.
- **Corregido en esta última pasada:** una descarga cortada por el usuario se anotaba como error grave; las métricas dejaban fuera las rutas a partir de la número 100; una anotación de validación estaba obsoleta.
- **No se repitió:** la carga, tras esos tres cambios.
- **Git:** sin confirmar nada. Los cambios están listos para revisar en [CAMBIOS](CAMBIOS.md).
- **Estado:** COMPLETADO CON LIMITACIONES. Lo que falta para producción está en [RELEASE_CHECKLIST](../RELEASE_CHECKLIST.md).

# Fase avanzada de validación

Hecha el 29 de diciembre de 2026, después de lo anterior. Las cifras de arriba son las de entonces.

| Fase | Objetivo | Resultado | Estado |
|---|---|---|---|
| 0. Estado inicial | Inventario y copia comprobada | 73 tablas y 31 documentos copiados y verificados. [CAMBIOS](CAMBIOS.md) | COMPLETADO |
| 1. Docker, revisión | Comprobar el entorno y la configuración | Ocho problemas corregidos sin ejecutar y siete más al hacerlo. [Informe](../DOCKER_REPORT.md) | COMPLETADO |
| 2. Docker, construcción | Imagen y análisis | 920 MB, sin avisos críticos ni altos y ninguno con arreglo pendiente | COMPLETADO |
| 3. Docker, funcionamiento | Arranque, reinicio y copias | 49 de 49 en navegador, datos conservados y restauración sin diferencias | COMPLETADO CON LIMITACIONES: sin servidor Linux ni dominio |
| 4. PostgreSQL externo | Migrar, aislar, concurrir y restaurar | Todo correcto en 17.12, con roles sin privilegios. [Detalle](../DATABASE.md#postgresql-externo) | COMPLETADO |
| 5. S3, ClamAV, correo, WhatsApp y firma | Probar los adaptadores | S3, ClamAV y correo, con programas reales en Docker; WhatsApp y firma, simulados | COMPLETADO CON LIMITACIONES: ningún servicio de terceros |
| 6. Inteligencia artificial | Fallos del proveedor y latencia | Con 21 preguntas simultáneas, el P95 baja de 562 a 299 ms | COMPLETADO CON LIMITACIONES: ningún proveedor real |
| 7. Recorrido completo | 27 pasos y causa de los fallos | 27 de 27. [Informe](../E2E_FINAL_REPORT.md) | COMPLETADO |
| 8. Seguridad | Alertas y dependencias | 176 alertas clasificadas, 0 pendientes. Dependencias sin avisos. Tres problemas más corregidos | COMPLETADO CON LIMITACIONES: sin intrusión externa |
| 9. Rendimiento | Contrastar las mediciones | Originales conservadas; repetidas G y una prueba corta sobre el código final | COMPLETADO CON LIMITACIONES: A a F no repetidos |
| 10. Interfaz | Cuatro tamaños y avisos | 69 pantallas en cada tamaño, sin fallos. Un fallo real corregido en la preparación de facturas | COMPLETADO |
| 11. Normativa | Separar lo comprobado de lo pendiente | [Tres grados](../LEGAL_COMPLIANCE_REPORT.md#qué-grado-de-comprobación-tiene-cada-cosa) | COMPLETADO CON LIMITACIONES: sin procesalista |
| 12. README | Desarrollo, Docker y PostgreSQL externo | Órdenes ejecutadas, también las de Docker | COMPLETADO |
| 13. Instalación limpia | Repetirla desde cero | Correcta, con 14 de 14 comprobaciones | COMPLETADO |
| 14. Integraciones | Inventario | [Tabla](../RELEASE_CHECKLIST.md#integraciones) | COMPLETADO |
| 15. Documentación | Actualizar y añadir tres informes | Enlaces comprobados | COMPLETADO |

**Un error propio.** La primera mejora de la búsqueda del asistente la empeoró con uso normal. Se detectó al repetir la carga, se corrigió y hay una prueba que lo vigila ([historia](../PERFORMANCE_REPORT.md#latencia-del-asistente)).

# Estrés y HTTPS en Docker

Hecho el 30 de diciembre de 2026.

| Trabajo | Resultado | Estado |
|---|---|---|
| HTTPS delante de la aplicación | Caddy, en una capa aparte. 49 de 49 pruebas de navegador a través de él | COMPLETADO CON LIMITACIONES: certificado propio |
| Estrés de todas las funciones | 25 operaciones encadenadas y 60 personas, sin errores | COMPLETADO |
| Límite | Unas 600 personas consultando | COMPLETADO |
| Caídas en plena carga | Lo confirmado y lo guardado coinciden | COMPLETADO |
| Resistencia y copia bajo carga | 20 minutos ([resultado](../STRESS_REPORT.md#resistencia)) | COMPLETADO |

**Fallos encontrados y corregidos:** IP falsificable detrás del proxy, buscador 12 veces más lento en Docker y falta de memoria. **Detalle:** [STRESS_REPORT](../STRESS_REPORT.md).

# Revisión contra el encargo original

Hecha el 30 de diciembre de 2026, releyendo sus 36 apartados.

| Hueco | Solución | Estado |
|---|---|---|
| El asistente fallaba en cinco de las nueve preguntas del apartado 19.1 | Cuatro herramientas nuevas y una evaluación de 20 casos | COMPLETADO |
| Ningún modelo de IA de verdad | `qwen3:8b` en el propio equipo, sin coste ([resultados](../AI.md#un-modelo-gratuito-en-su-propio-equipo)) | COMPLETADO |
| Informes sin rentabilidad ni gastos | Por expediente, por profesional y por concepto | COMPLETADO |
| Buscador sin actuaciones, mensajes ni filtros | Añadidos | COMPLETADO |
| Ficha del cliente sin tareas, presupuestos ni provisiones | Añadidos | COMPLETADO |
| Comunicaciones sin filtro por fecha, cliente ni expediente | Añadidos | COMPLETADO |
| Herramientas MCP sin su esquema | [MCP.md](../MCP.md), generado del servidor | COMPLETADO |
| Sin guía de protección de datos | [PRIVACY.md](../PRIVACY.md) | COMPLETADO CON LIMITACIONES: sin revisión jurídica |
| Sin OWASP ZAP | [Dos pasadas](../SECURITY_REPORT.md#owasp-zap) | COMPLETADO |
| WhatsApp sin plantillas ni adjuntos; correo sin recepción; Gmail, Outlook, Drive, LexNET y firma sin conexión | Dependen de cuentas o autorizaciones de terceros | PENDIENTE |

**Próxima fase:** desplegar en un servidor con su dominio y probar los servicios de terceros con credenciales y un presupuesto autorizado.
