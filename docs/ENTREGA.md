# Documento de entrega

Todo lo necesario para entender Folio, arrancarlo y probarlo. Son unos 15 minutos la primera vez.

## Qué es

**Folio es un CRM jurídico con inteligencia artificial para despachos españoles.** Reúne en un solo sitio clientes, expedientes, documentos, plazos procesales, agenda, tareas, comunicaciones y facturación, con un portal para el cliente y un asistente que responde sobre los datos del despacho.

Es una prueba técnica. Todas las personas, empresas y asuntos son inventados.

### Qué problema resuelve

| Necesidad del despacho | Cómo la cubre |
|---|---|
| No aceptar un asunto contra un cliente propio | Busca conflictos de intereses al dar de alta clientes y partes contrarias |
| No perder un plazo | Lo calcula según la norma, enseña el artículo y los días excluidos, y pide que alguien lo confirme |
| Encontrar qué dice un documento | Lee PDF, Word y escaneados, y contesta citando la página |
| Facturar lo trabajado | Horas, gastos y suplidos pasan a la factura, con IVA y retención |
| Informar al cliente | Un portal donde solo ve lo que el despacho comparte |
| Usar IA sin perder el control | La IA propone y una persona confirma. Nunca envía ni modifica nada sola |

### Cómo está hecho

| Capa | Tecnología |
|---|---|
| Servidor | Java 21 y Spring Boot 4 |
| Interfaz | React 19 y TypeScript |
| Datos | PostgreSQL 17, con cada despacho aislado en la propia base |
| IA | Modo local sin coste, o Claude, OpenAI u [Ollama en el propio equipo](AI.md#un-modelo-gratuito-en-su-propio-equipo) |
| Despliegue | Docker, con almacén de documentos S3, antivirus y HTTPS |

Más detalle en [ARCHITECTURE.md](ARCHITECTURE.md) y en las [decisiones tomadas](DECISIONS.md).

## Arrancar

### Opción A: sin Docker

Hacen falta **JDK 21** y **Node 22 o posterior**. La base de datos viene incluida. Desde la carpeta del proyecto:

```powershell
npm ci --prefix frontend
```
```powershell
npm run build --prefix frontend
```
```powershell
npm ci --prefix tools/ocr
```
```powershell
cd backend; .\mvnw.cmd spring-boot:test-run
```

Cuando aparezca `Started`, abra <http://localhost:8080>. Se para con Ctrl + C.

### Opción B: con Docker

Añade el antivirus, el almacén de documentos y un buzón de pruebas. Docker necesita 4 GB de memoria como mínimo.

1. Copie la configuración:

   ```powershell
   Copy-Item .env.example .env
   ```

2. Rellene en `.env` las contraseñas que están vacías (`DB_OWNER_PASSWORD`, `DB_APP_PASSWORD`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`), la `APP_SECRET_KEY` y `DEMO_PASSWORD`, con la contraseña que quiera para los usuarios de prueba. Este comando genera una `APP_SECRET_KEY` válida:

   ```powershell
   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
   ```

3. Arranque:

   ```powershell
   docker compose --env-file .env -f deploy/docker-compose.yml -f deploy/docker-compose.demo.yml up --build -d
   ```

Folio queda en <http://localhost:8080> y los correos que envía, en <http://localhost:8025>.

## Usuarios de prueba

**Contraseña de todos, en la opción A: `Folio-Demo-2026`.** En la opción B es la que haya puesto en `DEMO_PASSWORD`.

| Usuario | Persona y papel | Qué puede hacer |
|---|---|---|
| `marta@almenara.example` | Marta Soler, socia y administradora de Almenara | Todo: usuarios, configuración, informes, auditoría. También trabaja en Levante, para probar el cambio de despacho |
| `diego@almenara.example` | Diego Rey, abogado | Sus expedientes, plazos, documentos, facturas y el asistente. **El mejor para empezar** |
| `lucia@almenara.example` | Lucía Pons, abogada laboralista | Lo mismo, con otros expedientes |
| `raul@almenara.example` | Raúl Vidal, administración | Clientes, facturación e informes económicos. No ve plazos ni usa la IA |
| `nora@almenara.example` | Nora Gil, abogada en prácticas | Solo los tres expedientes que le asignan. En Facturación registra sus horas, sin ver facturas |
| `cliente@valdemar.example` | Construcciones Valdemar, cliente | Portal: sus asuntos y lo que el despacho comparte |
| `tomas@correo.example` | Tomás Herrera, cliente | Portal, con un asunto laboral |
| `ines@levante.example` | Inés Ferrer, administradora de Levante | Otro despacho, para comprobar que no ve nada de Almenara |
| `pablo@levante.example` | Pablo Costa, abogado de Levante | Abogado de ese otro despacho |
| `ane@nortelegal.example` | Ane Etxebarria, administradora de Norte Legal | Un tercer despacho, el más pequeño |

> Estas cuentas solo existen con los datos de demostración. **No las use nunca en un servidor real**: allí `SEED_DEMO` debe ser `false`.

## Qué probar

Entre como **Diego** salvo que se indique otra cosa.

| Prueba | Pasos | Qué debe ver |
|---|---|---|
| 1. Un asunto por dentro | Expedientes › 2026/001 | Partes, documentos, bitácora, plazos y economía de una reclamación por obra impagada |
| 2. Preguntar a la IA | Asistente: «¿Qué importe se reclama en la demanda del 2026/001?» | Las frases con los 48.350 euros. Cada cita abre su documento |
| 3. La IA no actúa sola | Asistente: «Crea una tarea para llamar al procurador el viernes» | Una propuesta. La tarea no existe hasta que usted confirma |
| 4. Conflicto de intereses | Crear › Expediente, con «Construcciones Valdemar» como parte contraria | Avisa de que es cliente y exige una decisión con su motivo |
| 5. Calcular un plazo | Plazos procesales › Nuevo plazo | El artículo aplicado, los días excluidos y el vencimiento, pendiente de confirmar |
| 6. Buscar | Ctrl + K y «Valdemar» | Clientes, expedientes, documentos y facturas, con filtros por tipo |
| 7. Facturar | Expediente › Economía › Preparar factura | Reúne horas y gastos. Una vez emitida no se puede cambiar |
| 8. Permisos | Entre como **Nora** | Tres expedientes en lugar de los diez de Diego, y ninguna factura |
| 9. Portal del cliente | Entre como **cliente@valdemar.example** | Solo sus asuntos y lo compartido, sin notas internas |
| 10. Aislamiento | Entre como **Inés** y busque «Valdemar» | Ningún resultado: es de otro despacho |
| 11. Informes | Entre como **Marta** › Informes | Facturación, rentabilidad por expediente y por profesional |

Para una presentación hay un [guion de 20 minutos](DEMO.md). El uso diario está en la [guía de uso](USER_GUIDE.md).

## Resultados de las pruebas

| Prueba | Resultado |
|---|---|
| Automáticas del servidor | 173 de 173 |
| Automáticas de la interfaz | 25 de 25 |
| En navegador, como una persona | 50 de 50 |
| Preguntas al asistente, modo local | 20 de 20 |
| Preguntas a un modelo real (Ollama) | 58 y 60 de 60, en dos pasadas |
| Ataque automático con OWASP ZAP | 0 fallos |
| Estrés: 60 personas tramitando asuntos completos | 24.424 peticiones, 0 errores |
| Estrés: máximo cumpliendo los objetivos de respuesta | 600 personas consultando a la vez, en un solo equipo |
| Cortar servicios en plena carga | Nada de lo confirmado se perdió |

El detalle está en los informes de [pruebas](TEST_REPORT.md), [seguridad](SECURITY_REPORT.md) y [estrés](STRESS_REPORT.md).

## Qué falta

**Está listo como prueba técnica y demostración, no para trabajar con clientes reales.**

| Pendiente | Por qué |
|---|---|
| Probar Claude y OpenAI en la nube | Requieren una clave de pago. Con un modelo propio en Ollama sí funciona |
| WhatsApp | Requiere una cuenta de empresa de Meta. Faltan plantillas y adjuntos |
| Gmail, Outlook, Drive y recibir correo | Sin hacer. Hoy solo envía |
| LexNET | No hay conexión directa: se importa el archivo descargado |
| Firma electrónica | Simulada, y la pantalla lo dice |
| VeriFactu | No se cumple todavía. Hace falta para facturar de verdad |
| Revisión externa | Prueba de intrusión, revisión de un procesalista y evaluación de protección de datos |

El estado de cada apartado, con su evidencia, está en la [lista de entrega](RELEASE_CHECKLIST.md).

## Si algo falla

| Problema | Solución |
|---|---|
| El puerto 8080 está ocupado | Antes de arrancar: `$env:PORT = "8090"` en la opción A, o `PORT=8090` en `.env` |
| La página sale en blanco o no existe | Falta `npm run build --prefix frontend` |
| No reconoce un documento escaneado | Falta `npm ci --prefix tools/ocr` |
| Tras cinco contraseñas erróneas no deja entrar | Espere 15 minutos: es el bloqueo de seguridad |
| Los plazos de ejemplo han vencido | Los datos se crean con la fecha del primer arranque. Pare Folio, borre `backend/data` y arranque de nuevo |
| Docker se queda parado al arrancar | Dele más memoria en Settings › Resources |
