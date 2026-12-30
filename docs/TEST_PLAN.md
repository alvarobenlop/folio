# Plan de pruebas

Los resultados están en [TEST_REPORT.md](TEST_REPORT.md).

## Principios

- El mismo motor que en producción: PostgreSQL 17 real, con el rol restringido y RLS activa.
- Solo se sustituyen los servicios externos, por un servidor HTTP local que imita sus respuestas.
- Cada error encontrado deja una prueba que lo reproduce, cuando es posible.
- Los plazos se comprueban con fechas calculadas a mano sobre el calendario del BOE.

## Niveles

| Nivel | Qué cubre | Orden |
|---|---|---|
| Unitarias | Cálculo de plazos, importes, huella de facturación, cifrado, lectura de resoluciones y textos hostiles | `mvnw test` |
| Integración | Las operaciones por HTTP con seguridad, transacciones y base reales | `mvnw test` |
| Servidor real | Cookies, CSRF, sesiones, bloqueo y segundo factor contra el servidor web de verdad (`RealServerIT`) | `mvnw test` |
| Aislamiento | 600 peticiones simultáneas de dos despachos sobre 6 conexiones (`IsolationIT`) | `mvnw test` |
| Legal | Precepto literal de cada regla y festivos de cada territorio (`LegalIT`) | `mvnw test` |
| Contraste legal | El BOE sigue diciendo lo mismo | `python tools/boe.py`, `python tools/festivos.py` |
| Interfaz | Formatos, cliente HTTP, hooks y formularios | `npm test --prefix frontend` |
| Estilo y tipos | Oxlint y TypeScript | `npm run lint --prefix frontend`, `npm run build --prefix frontend` |
| Contrato | El JSON real de cada consulta frente a su tipo de TypeScript | `npm run contract --prefix frontend` |
| Extremo a extremo | Recorridos en navegador, accesibilidad, móvil y errores de consola | `npm run e2e --prefix frontend` |
| Carga | Perfiles A a G | `loadtest/run.sh A` |
| Estático | Errores y patrones inseguros | `mvnw -Panalysis -DskipTests spotbugs:spotbugs` |
| Dependencias | Avisos de seguridad | `python tools/osv.py`, `npm audit` |

## Escenarios de extremo a extremo

1. Cliente: valida, guarda, detecta duplicados, se edita y queda en el historial.
2. Expediente con una parte contraria que ya es cliente: exige decidir el conflicto.
3. Documentos: subir, leer, versionar, compartir y descargar.
4. Plazo calculado con regla, trazado, confirmado y visible en la agenda.
5. Presupuesto, factura y cobros parciales.
6. Asistente: responde con fuentes, propone y no ejecuta sin confirmación.
7. Portal: el cliente solo ve lo suyo, escribe y el despacho lo recibe.
8. Un despacho no puede ver nada de otro.
9. Conflicto desde un potencial cliente que ya fue parte contraria: no se acepta solo.

Además, un [recorrido de 27 pasos](E2E_FINAL_REPORT.md) con datos propios, el recorrido completo de demostración en un solo flujo, de la entrada a la auditoría y con acceso real del cliente a su portal, y catorce pruebas de módulos: conversión de potenciales, importación, automatizaciones, invitación con segundo factor, provisiones, notificaciones judiciales, MCP, papelera, informes, comunicaciones, CSRF, seudonimización, borradores y conciliación.

## Seguridad

| Amenaza | Comprobación |
|---|---|
| Acceso a datos de otro despacho | Por API, por SQL directo con el rol de la aplicación, por IA y por MCP |
| Escalada de permisos | Cambiar el propio papel, asignar campos no admitidos |
| Inyección SQL y XSS | Textos hostiles en búsquedas, orden, nombres y archivos |
| Archivos | Tipo falso, nombres con rutas, tamaño, enlaces caducados o alterados |
| Inyección de instrucciones | Documento que ordena actuar o filtrar datos |
| Sesión | CSRF, cierre remoto, bloqueo, segundo factor reutilizado |

## Carga

Datos: 5.000 clientes, 8.000 expedientes, 24.000 tareas, 6.000 plazos, 5.000 citas, 40.000 actuaciones, 40.000 apuntes de horas, 4.000 documentos con 20.000 fragmentos y 4.000 facturas en un solo despacho.

| Perfil | Usuarios | Duración |
|---|---|---|
| A | 25 | 10 min |
| B | 50 | 10 min |
| C | 100 | 10 min |
| D | Picos progresivos de 100, 200, 300, 400, 500 y 600, con descansos en 20 | 8 min |
| E | 50 | 30 min |
| F | Los picos de D con 600 cuentas distintas y los límites de producción | 8 min |
| G | Una persona supera el límite del asistente mientras otras 20 lo usan | Menos de 1 min |

Contra los contenedores ([docker.sh](../loadtest/docker.sh), [resultados](STRESS_REPORT.md)):

| Perfil | Personas | Duración |
|---|---|---|
| funciones | 5, 10, 20, 40 y 60, cada una con asuntos completos | 4 min |
| limite | De 200 a 2.000 | 5 min |
| caidas | 60 consultando y 10 con asuntos completos, mientras se cortan servicios | 4 min |
| resistencia | Las mismas, sin cortes | 20 min |

Reparto: alrededor de un 85 % de consultas y un 15 % con escritura o asistente, con pausas de 2 a 5 segundos. Objetivos: P95 inferior a 500 ms, P99 inferior a 1.500 ms y menos del 1 % de errores.

## Integración continua

En cada cambio, [GitHub Actions](../.github/workflows/ci.yml) pasa las pruebas del servidor y de la interfaz, construye la imagen, arranca los contenedores y ejecuta `smoke.py`. Las de navegador, la carga y la evaluación de la IA se lanzan a mano.
