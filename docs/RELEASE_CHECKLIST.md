# Lista de entrega

Estado a 30 de diciembre de 2026. «Evidencia» indica dónde comprobarlo.

| Estado | Significado |
|---|---|
| COMPLETADO | Hecho y comprobado ejecutándolo |
| CON LIMITACIONES | Funciona; lo que falta está escrito |
| PENDIENTE | No hecho o no comprobado |
| SIMULADO | Imita un servicio externo, y así se muestra |

## Para qué está lista

| Nivel | Estado | Por qué |
|---|---|---|
| 1. Demostración local | **Lista** | Datos ficticios, guion y 50 pruebas de navegador superadas |
| 2. Entrega como prueba técnica | **Lista** | Código, pruebas, contenedores e informes completos |
| 3. Despliegue controlado, con pocos usuarios y datos ficticios | **Lista para intentarlo** | Contenedores, HTTPS, alta del primer despacho, copias y estrés, probados en Docker Desktop. Falta un servidor con su dominio, que es lo que comprobará el certificado público |
| 4. Producción con clientes reales | **No** | Además de lo anterior, faltan credenciales reales, intrusión externa, revisión de un procesalista, protección de datos y VeriFactu |

## Calidad

| Aspecto | Estado | Evidencia |
|---|---|---|
| Compilación | COMPLETADO | [TEST_REPORT](TEST_REPORT.md#contrato-estilo-y-tipos) |
| Pruebas automáticas | COMPLETADO | 173 de servidor, 25 de interfaz y 50 de navegador, todas superadas. Las de navegador, también contra los contenedores y por HTTPS, con las 49 que había entonces |
| Integración continua | PENDIENTE de publicar en GitHub | [Flujo](../.github/workflows/ci.yml) preparado. Sus pasos de servidor y de contenedores se han ejecutado a mano en Linux; falta verlo funcionar en GitHub |
| Migraciones, desde cero y como actualización | COMPLETADO | [TEST_REPORT](TEST_REPORT.md#migraciones) |
| Instalación limpia con el README | COMPLETADO | Copia de los archivos del repositorio en una carpeta vacía, con las dependencias ya descargadas en el equipo: instalación y paquete en 19 segundos |
| Paquete `.jar` con un PostgreSQL limpio y dos roles | COMPLETADO | El de esa copia limpia: arranca en 6 s, migra y supera 14 de 14 comprobaciones. Tras reiniciar la base y la aplicación, los datos siguen. PostgreSQL 17.12, instalado aparte |
| Copia y restauración | COMPLETADO | Con los guiones de `deploy` en Docker y con copias físicas ([detalle](BACKUP_RESTORE_REPORT.md)) |
| Aislamiento y permisos | COMPLETADO | [SECURITY_REPORT](SECURITY_REPORT.md#control-de-acceso) |
| Seguridad | CON LIMITACIONES | Sin vulnerabilidades conocidas pendientes; falta una prueba de intrusión externa |
| Rendimiento | CON LIMITACIONES | Objetivos cumplidos en los perfiles A a G, en un solo equipo. A a F son anteriores a los últimos cambios ([PERFORMANCE_REPORT](PERFORMANCE_REPORT.md)) |
| Normativa | CON LIMITACIONES | Contrastada con el BOE; falta la revisión de un procesalista ([detalle](LEGAL_COMPLIANCE_REPORT.md)) |
| Interfaz en cuatro resoluciones | COMPLETADO | [UI_REVIEW](UI_REVIEW.md) |
| Docker | CON LIMITACIONES | Imagen, composición, HTTPS y servicios probados en Docker Desktop. Sin servidor Linux ni dominio ([detalle](DOCKER_REPORT.md)) |
| Estrés y caídas | COMPLETADO | 60 personas con asuntos completos sin errores, límite en unas 600 consultando y ningún dato perdido al cortar servicios. Repetido con la versión final ([STRESS_REPORT](STRESS_REPORT.md)) |

## Integraciones

Ninguna conexión externa se presenta como probada si solo se ha usado un simulador. S3, ClamAV y el correo se han probado con programas reales en Docker, dentro del equipo. **No se ha llamado a ningún servicio de terceros.**

| Integración | Estado | Credenciales que necesita | Cómo se ha probado |
|---|---|---|---|
| Asistente en modo local | COMPLETADO | Ninguna | Directamente: 20 de 20 en la [evaluación](AI.md#qué-tal-responde). Son reglas y búsqueda, no un modelo generativo |
| MCP | COMPLETADO | Token personal que crea cada persona | Directamente, con permisos y revocación |
| Claude (Anthropic) | PENDIENTE de credenciales | `ANTHROPIC_API_KEY` | Servidor simulado |
| Modelo propio con Ollama | COMPLETADO | Ninguna | Con `qwen3:8b` de verdad: 58 y 60 de 60 en dos pasadas. La primera tuvo dos esperas agotadas sin causa conocida. Un modelo pequeño se equivoca más ([límites](AI.md#un-modelo-gratuito-en-su-propio-equipo)) |
| OpenAI | PENDIENTE de credenciales | `OPENAI_API_KEY` | Servidor simulado. El mismo adaptador funciona con Ollama |
| Correo (SMTP) | CON LIMITACIONES | `SMTP_HOST`, usuario y contraseña | Mailpit real en Docker, sin usuario ni cifrado. Falta un proveedor de correo de verdad |
| WhatsApp Business | PENDIENTE de una cuenta de Meta | Token, número y secreto, desde la pantalla de integraciones | Servidor simulado |
| S3 | COMPLETADO | `S3_*` | RustFS real en Docker. No se ha probado con Amazon |
| ClamAV | COMPLETADO | `CLAMAV_HOST` | ClamAV 1.5.5 real en Docker |
| LexNET | CON LIMITACIONES | No existe conexión | Importación de archivos descargados a mano |
| Google Calendar y Microsoft 365 | NO DISPONIBLE | No existe conexión | Solo se descarga la agenda en `.ics` |
| Firma electrónica | SIMULADA | No existe conexión | La simulación, que se presenta como tal y no tiene validez jurídica |
| VeriFactu | PENDIENTE | No existe conexión | Solo la huella encadenada ([detalle](LEGAL_COMPLIANCE_REPORT.md#verifactu)) |

Qué hace cada una cuando algo falla:

| Integración | Autenticación | Si falla | Límites |
|---|---|---|---|
| Claude y OpenAI | Clave en el servidor | Hasta dos reintentos, aviso claro y registro sin contenido ([casos](AI.md)) | Tope diario de tokens por despacho. Los nombres se seudonimizan, pero no es infalible |
| Correo | Usuario y contraseña, con STARTTLS obligatorio | 503 y no se guarda nada a medias. Un mensaje rechazado se puede reintentar | Sin recepción de correos ni confirmación de entrega |
| WhatsApp | Token cifrado en la base. Los avisos de Meta se aceptan solo firmados | El mensaje queda sin enviar y se puede repetir | Fuera de las 24 horas no se puede escribir: no hay plantillas de Meta ni avisos de lectura |
| S3 | Claves en el servidor | 503 y el documento no se registra | Folio cifra antes de enviar. Sin direcciones firmadas de S3 ni versiones del depósito |
| ClamAV | Ninguna: debe estar en red privada | 503 y el archivo no se guarda | Sin configurar, el archivo se marca como «no analizado» |

## Antes de una demostración

1. `npm ci` y `npm run build` en `frontend`; `npm ci` en `tools/ocr`.
2. `backend/dev.sh --reset` para partir de datos limpios.
3. Entrar con `marta@almenara.example` ([contraseña](../README.md#usuarios-de-demostración)).
4. Seguir el [guion de la demostración](DEMO.md).

## Antes de producción

- [ ] Desplegar en el servidor definitivo con la capa `tls`, su dominio y al menos 8 GB para Docker.
- [ ] Reconstruir la imagen con `--no-cache`, buscar versiones nuevas de Caddy, PostgreSQL y ClamAV, y repetir el análisis con Trivy.
- [ ] Variables obligatorias definidas: `APP_SECRET_KEY`, `APP_BASE_URL`, las de base de datos y `COOKIE_SECURE=true`.
- [ ] `SEED_DEMO=false`. Las cuentas de demostración no deben existir.
- [ ] Clave de cifrado en un gestor de secretos, separada de las copias.
- [ ] Copias programadas con `deploy/backup.sh` y restauración ensayada en ese servidor.
- [ ] Credenciales reales probadas una a una: IA, correo y WhatsApp.
- [ ] Prueba de intrusión externa.
- [ ] Reglas de plazo revisadas por un procesalista y fiestas locales cargadas.
- [ ] Evaluación de impacto de protección de datos y contratos de encargado.
- [ ] Facturación adaptada a VeriFactu si se va a comercializar.

El PostgreSQL embebido es solo para desarrollo y demostración.
