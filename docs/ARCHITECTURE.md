# Arquitectura

Un monolito modular: un proceso Spring Boot que sirve la API y la interfaz React, y una base PostgreSQL. Los límites entre dominios son paquetes, no servicios.

```mermaid
flowchart LR
  N[Navegador<br>React] -->|cookie + CSRF| A
  P[Cliente de IA<br>MCP] -->|token personal| A
  subgraph A[Folio · Spring Boot]
    S[Seguridad y despacho activo] --> D[Módulos de dominio]
    D --> E[Eventos y automatizaciones]
  end
  A --> DB[(PostgreSQL<br>RLS)]
  A --> F[(Disco o S3<br>cifrado)]
  A -.opcional.-> X[Claude u OpenAI<br>SMTP, WhatsApp, ClamAV]
```

## Tecnología

| Capa | Elección |
|---|---|
| Servidor | Java 21, Spring Boot 4.1, Spring Security 7, JPA/Hibernate 7 y SQL explícito para lecturas |
| Datos | PostgreSQL 17, Flyway, `pg_trgm`, `unaccent`, búsqueda de texto en español |
| Interfaz | React 19, TypeScript 7, Vite 8, TanStack Query, React Router |
| Documentos | PDFBox y openhtmltopdf (PDF), Apache POI (DOCX, XLSX), OCR con Tesseract |
| Pruebas | JUnit, PostgreSQL real embebido, Playwright con axe, Gatling |

## Módulos del servidor (`es.folio`)

| Paquete | Responsabilidad |
|---|---|
| `security`, `tenant` | Sesión, permisos, límite de peticiones, despacho activo |
| `identity` | Acceso, segundo factor, invitaciones, usuarios, roles, alta de despachos |
| `crm` | Clientes, contactos, potenciales, conflictos de intereses |
| `cases` | Expedientes, partes, estados, bitácora |
| `documents` | Subida, versiones, almacenamiento cifrado, texto y OCR, plantillas, PDF y DOCX |
| `agenda` | Plazos y su cálculo, citas, tareas, avisos, notificaciones judiciales |
| `billing` | Presupuestos, encargos, facturas, cobros, provisiones, horas, gastos, igualas |
| `comms`, `portal` | Mensajería y espacio del cliente |
| `ai` | Proveedores, asistente, recuperación con citas, seudonimización, herramientas y MCP |
| `automation` | Reglas por evento y avisos periódicos |
| `reports`, `data`, `audit`, `integrations` | Informes, importación y exportación, papelera, auditoría, conexiones |

Las escrituras pasan por servicios transaccionales; las lecturas son SQL a registros Java. La interfaz no decide permisos: oculta lo que no procede y el servidor lo vuelve a comprobar.

## Aislamiento entre despachos

1. **Contexto.** Cada conexión prestada recibe `app.org_id`, `app.user_id` y `app.system`. El identificador sale de la sesión, nunca de la petición.
2. **Seguridad por filas.** Toda tabla con `org_id` tiene una política RLS. El rol de la aplicación no es propietario ni tiene `BYPASSRLS`. Sin contexto no se ve ninguna fila.
3. **Claves compuestas.** Las relaciones incluyen `org_id`: la base rechaza una factura de un despacho que apunte a un cliente de otro.
4. **Hibernate `@TenantId`.** Añade el filtro a las consultas de entidades.

Una prueba recorre el catálogo de PostgreSQL y falla si una tabla nueva con `org_id` no tiene RLS. Los trabajos periódicos usan un modo de sistema explícito y acotado (`TenantRunner`).

Dentro del despacho, el acceso depende del permiso y de la asignación: quien no tiene «Ver todos los expedientes» solo llega a los suyos, y la misma condición se aplica en listados, buscador, documentos, IA y MCP.

## Seguridad

| Tema | Medida |
|---|---|
| Sesión | Token aleatorio en cookie `HttpOnly`, `SameSite`, guardado como hash; caducidad total y por inactividad; cierre remoto |
| Contraseñas | Mínimo 12 caracteres, hash adaptativo, bloqueo de 15 minutos tras varios fallos, mismo mensaje exista o no la cuenta |
| Segundo factor | TOTP sin reutilización de códigos y códigos de recuperación |
| CSRF, XSS, enmarcado | Token doble, CSP `default-src 'self'`, sin HTML de usuario en la interfaz, `frame-ancestors` |
| Archivos | Tipo comprobado por contenido, antivirus, cifrado AES-256-GCM, enlaces firmados de un solo propósito y corta vida |
| Secretos | Solo en variables de entorno o cifrados en la base; nunca se devuelven |
| Trazabilidad | Auditoría y registro de accesos sin permiso de modificación ni borrado para la aplicación |
| SSRF | Las direcciones de proveedores las fija el servidor, no el usuario |

## Procesos en segundo plano

- **Texto de documentos:** la cola es la tabla de versiones; tras un reinicio se retoma lo pendiente.
- **Avisos:** cada cinco minutos, con una clave única por aviso para no repetirlo.
- **Automatizaciones:** tras confirmar la transacción que originó el evento. No hay bandeja de salida transaccional: si el proceso cae justo entre ambos momentos, la automatización no se lanza ([hoja de ruta](ROADMAP.md)).

## Cuando falla un servicio

- **Base de datos:** las peticiones responden 503 y la aplicación deja de darse por disponible, para que un balanceador no le envíe tráfico. El proceso sigue vivo y se recupera solo.
- **Correo, antivirus y almacén de documentos:** solo falla lo que los necesita, con 503 y sin guardar nada a medias.
- **Proveedor de IA:** el resto de la aplicación sigue. Mientras se le espera no se retiene ninguna conexión a la base.

Copias y recuperación: [BACKUP_RESTORE_REPORT](BACKUP_RESTORE_REPORT.md).

## Observabilidad

Salud y métricas de Prometheus en el puerto 8081, solo local por defecto. Los errores inesperados devuelven un identificador que aparece en el registro, sin detalles internos.
