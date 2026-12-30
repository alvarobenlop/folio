# API

JSON sobre HTTP en `/api`. En el arranque local, el contrato OpenAPI está en `/v3/api-docs` y se explora en `/swagger-ui.html`; en producción se activa con `API_DOCS=true`.

## Convenciones

- **Sesión:** `POST /api/auth/login` deja la cookie `FOLIO_SESSION`. Los clientes externos usan MCP, no esta API.
- **CSRF:** copie la cookie `XSRF-TOKEN` en la cabecera `X-XSRF-TOKEN` en todo lo que no sea `GET`.
- **Listas:** `page` (desde 0), `size` (máximo 200), `q` y `sort` (`campo` ascendente, `-campo` descendente). Devuelven `{items, total, page, size}`.
- **Fechas:** `AAAA-MM-DD`; instantes en ISO 8601. Importes en euros con dos decimales.
- **Concurrencia:** las fichas llevan `version`. Guardar una versión antigua devuelve 409.
- **Archivos:** `POST /api/documents/{id}/link` da un enlace firmado de corta duración hacia `/api/files/{token}`.

## Errores

```json
{ "status": 422, "code": "NO_VALIDO", "message": "NIF no válido", "fields": { "taxId": "NIF no válido" } }
```

| Estado | Significado |
|---|---|
| 401 | Sin sesión |
| 403 | Sin permiso, falta el segundo factor o token CSRF ausente |
| 404 | No existe **o no es accesible**: no se distingue |
| 409 | Duplicado, versión antigua, conflicto de intereses por resolver, u otra operación usaba los mismos datos (`REINTENTAR`: no se ha guardado nada) |
| 422 | Datos no válidos |
| 429 | Demasiadas peticiones |
| 503 | Un servicio del que depende la petición no responde. El código dice cuál: `NO_DISPONIBLE` (base de datos), `CORREO`, `ALMACEN` o `ANTIVIRUS`. No se ha guardado nada; se puede repetir |

### Conflicto de intereses

Crear un cliente, una parte contraria o un expediente con coincidencias devuelve 409 `CONFLICTO_INTERESES` y `fields.checkId`. Tras decidir en `POST /api/conflicts/{id}/decision`, se repite la petición con ese identificador. Si los datos cambian entre medias, `CONFLICTO_DESACTUALIZADO`.

## Rutas

Generado con `python tools/apidoc.py`. Un guion indica que basta con la sesión, o que la ruta es pública o comprueba el acceso dentro (acceso, enlaces firmados, webhook con firma, MCP con token).

<!-- rutas -->

### agenda

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/agenda` | `calendar.use` |
| GET | `/api/agenda.ics` | `calendar.use` |
| POST | `/api/appointments` | `calendar.use` |
| DELETE | `/api/appointments/{id}` | `calendar.use` |
| GET | `/api/appointments/{id}` | `calendar.use` |
| PUT | `/api/appointments/{id}` | `calendar.use` |
| GET | `/api/calendars` | `deadlines.read` |
| POST | `/api/calendars` | `settings.manage` |
| DELETE | `/api/calendars/{id}` | `settings.manage` |
| GET | `/api/deadline-rules` | `deadlines.read` |
| GET | `/api/deadline-rules/{id}/provisions` | `deadlines.read` |
| GET | `/api/deadlines` | `deadlines.read` |
| POST | `/api/deadlines` | `deadlines.write` |
| POST | `/api/deadlines/calculate` | `deadlines.read` |
| DELETE | `/api/deadlines/{id}` | `deadlines.write` |
| GET | `/api/deadlines/{id}` | `deadlines.read` |
| PUT | `/api/deadlines/{id}` | `deadlines.write` |
| POST | `/api/deadlines/{id}/cancel` | `deadlines.write` |
| POST | `/api/deadlines/{id}/complete` | `deadlines.write` |
| POST | `/api/deadlines/{id}/confirm` | `deadlines.confirm` |
| GET | `/api/notices` | `deadlines.read` |
| POST | `/api/notices/import` | `deadlines.write` |
| GET | `/api/notices/{id}` | `deadlines.read` |
| POST | `/api/notices/{id}/confirm` | `deadlines.write` |
| POST | `/api/notices/{id}/discard` | `deadlines.write` |
| GET | `/api/notifications` | — |
| POST | `/api/notifications/read` | — |
| GET | `/api/tasks` | `tasks.use` |
| POST | `/api/tasks` | `tasks.use` |
| DELETE | `/api/tasks/{id}` | `tasks.use` |
| GET | `/api/tasks/{id}` | `tasks.use` |
| PUT | `/api/tasks/{id}` | `tasks.use` |
| POST | `/api/tasks/{id}/comments` | `tasks.use` |
| POST | `/api/tasks/{id}/status` | `tasks.use` |

### ai

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/ai/actions` | `ai.use` |
| POST | `/api/ai/actions/{id}/confirm` | `ai.use` |
| POST | `/api/ai/actions/{id}/reject` | `ai.use` |
| POST | `/api/ai/anonymize` | `ai.use` |
| POST | `/api/ai/ask` | `ai.use` |
| GET | `/api/ai/cases/{id}/mappings` | `audit.read` |
| POST | `/api/ai/cases/{id}/summary` | `ai.use` |
| PUT | `/api/ai/config` | `settings.manage` |
| GET | `/api/ai/conversations` | `ai.use` |
| DELETE | `/api/ai/conversations/{id}` | `ai.use` |
| GET | `/api/ai/conversations/{id}` | `ai.use` |
| POST | `/api/ai/documents/{id}/analysis` | `ai.use` |
| GET | `/api/ai/drafts` | `ai.use` |
| POST | `/api/ai/drafts` | `ai.use` |
| GET | `/api/ai/drafts/{id}` | `ai.use` |
| PUT | `/api/ai/drafts/{id}` | `ai.use` |
| POST | `/api/ai/drafts/{id}/approve` | `documents.write` |
| POST | `/api/ai/drafts/{id}/discard` | `ai.use` |
| GET | `/api/ai/drafts/{id}/export` | `ai.use` |
| POST | `/api/ai/reidentify` | `ai.use` |
| GET | `/api/ai/requests` | `ai.use` |
| GET | `/api/ai/search` | `ai.use` |
| GET | `/api/ai/status` | `ai.use` |
| GET | `/api/ai/tool-permissions` | `users.manage` |
| PUT | `/api/ai/tool-permissions` | `users.manage` |
| GET | `/api/ai/tools` | `ai.use` |
| POST | `/mcp` | — |

### automation

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/automations` | `automations.manage` |
| POST | `/api/automations` | `automations.manage` |
| GET | `/api/automations/executions` | `automations.manage` |
| DELETE | `/api/automations/{id}` | `automations.manage` |
| PUT | `/api/automations/{id}` | `automations.manage` |

### billing

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/billing/summary` | `billing.read` |
| GET | `/api/budgets` | `billing.read` |
| POST | `/api/budgets` | `billing.write` |
| DELETE | `/api/budgets/{id}` | `billing.write` |
| GET | `/api/budgets/{id}` | `billing.read` |
| PUT | `/api/budgets/{id}` | `billing.write` |
| POST | `/api/budgets/{id}/decision` | `billing.write` |
| POST | `/api/budgets/{id}/duplicate` | `billing.write` |
| GET | `/api/budgets/{id}/export` | `billing.read` |
| POST | `/api/budgets/{id}/invoice` | `billing.write` |
| POST | `/api/budgets/{id}/letter` | `billing.write` |
| POST | `/api/budgets/{id}/send` | `billing.write` |
| GET | `/api/cases/{id}/economy` | `billing.read` |
| GET | `/api/expenses` | `billing.read` |
| POST | `/api/expenses` | `billing.write` |
| DELETE | `/api/expenses/{id}` | `billing.write` |
| GET | `/api/invoices` | `billing.read` |
| POST | `/api/invoices` | `billing.write` |
| GET | `/api/invoices/chain` | `billing.issue` |
| POST | `/api/invoices/from-case` | `billing.write` |
| POST | `/api/invoices/reconcile` | `billing.write` |
| DELETE | `/api/invoices/{id}` | `billing.write` |
| GET | `/api/invoices/{id}` | `billing.read` |
| PUT | `/api/invoices/{id}` | `billing.write` |
| GET | `/api/invoices/{id}/export` | `billing.read` |
| POST | `/api/invoices/{id}/issue` | `billing.issue` |
| POST | `/api/invoices/{id}/payments` | `billing.write` |
| POST | `/api/invoices/{id}/rectify` | `billing.issue` |
| GET | `/api/letters` | `billing.read` |
| GET | `/api/letters/{id}` | `billing.read` |
| PUT | `/api/letters/{id}` | `billing.write` |
| GET | `/api/letters/{id}/export` | `billing.read` |
| POST | `/api/letters/{id}/send` | `billing.write` |
| GET | `/api/recurring-fees` | `billing.read` |
| POST | `/api/recurring-fees` | `billing.write` |
| PUT | `/api/recurring-fees/{id}` | `billing.write` |
| GET | `/api/retainers` | `billing.read` |
| POST | `/api/retainers` | `billing.write` |
| GET | `/api/retainers/{id}/movements` | `billing.read` |
| POST | `/api/retainers/{id}/movements` | `billing.write` |
| GET | `/api/templates` | `cases.read` |
| PUT | `/api/templates/{id}` | `settings.manage` |
| GET | `/api/time-entries` | `time.write` |
| POST | `/api/time-entries` | `time.write` |
| DELETE | `/api/time-entries/{id}` | `time.write` |
| PUT | `/api/time-entries/{id}` | `time.write` |

### cases

| Método | Ruta | Permiso |
|---|---|---|
| DELETE | `/api/activities/{id}` | `cases.content` |
| PUT | `/api/activities/{id}` | `cases.content` |
| GET | `/api/cases` | `cases.read` |
| POST | `/api/cases` | `cases.write` |
| DELETE | `/api/cases/{id}` | `cases.delete` |
| GET | `/api/cases/{id}` | `cases.read` |
| PUT | `/api/cases/{id}` | `cases.write` |
| GET | `/api/cases/{id}/activities` | `cases.content` |
| POST | `/api/cases/{id}/activities` | `cases.content` |
| GET | `/api/cases/{id}/audit` | `cases.content` |
| POST | `/api/cases/{id}/parties` | `cases.write` |
| DELETE | `/api/cases/{id}/parties/{party}` | `cases.write` |
| PUT | `/api/cases/{id}/parties/{party}` | `cases.write` |
| POST | `/api/cases/{id}/status` | `cases.write` |
| GET | `/api/cases/{id}/status-history` | `cases.read` |
| GET | `/api/catalogs` | — |
| POST | `/api/catalogs/areas` | `settings.manage` |
| PUT | `/api/catalogs/areas/{id}` | `settings.manage` |
| POST | `/api/catalogs/statuses` | `settings.manage` |
| PUT | `/api/catalogs/statuses/{id}` | `settings.manage` |

### comms

| Método | Ruta | Permiso |
|---|---|---|
| DELETE | `/api/messages/{id}` | `communications.use` |
| PUT | `/api/messages/{id}` | `communications.use` |
| POST | `/api/messages/{id}/send` | `communications.use` |
| GET | `/api/threads` | `communications.use` |
| POST | `/api/threads` | `communications.use` |
| GET | `/api/threads/{id}` | `communications.use` |
| POST | `/api/threads/{id}/close` | `communications.use` |
| POST | `/api/threads/{id}/messages` | `communications.use` |
| POST | `/api/threads/{id}/received` | `communications.use` |
| POST | `/api/threads/{id}/suggest` | `ai.use` |

### crm

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/clients` | `clients.read` |
| POST | `/api/clients` | `clients.write` |
| DELETE | `/api/clients/{id}` | `clients.delete` |
| GET | `/api/clients/{id}` | `clients.read` |
| PUT | `/api/clients/{id}` | `clients.write` |
| GET | `/api/clients/{id}/timeline` | `clients.read` |
| GET | `/api/conflicts` | `conflicts.decide` |
| POST | `/api/conflicts` | `clients.write` |
| GET | `/api/conflicts/{id}` | `clients.write` |
| POST | `/api/conflicts/{id}/decision` | `conflicts.decide` |
| GET | `/api/contacts` | `clients.read` |
| POST | `/api/contacts` | `clients.write` |
| DELETE | `/api/contacts/{id}` | `clients.write` |
| PUT | `/api/contacts/{id}` | `clients.write` |
| GET | `/api/leads` | `leads.manage` |
| POST | `/api/leads` | `leads.manage` |
| DELETE | `/api/leads/{id}` | `leads.manage` |
| PUT | `/api/leads/{id}` | `leads.manage` |
| POST | `/api/leads/{id}/convert` | `clients.write` |
| GET | `/api/leads/{id}/events` | `leads.manage` |
| POST | `/api/leads/{id}/events` | `leads.manage` |

### data

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/exports` | `exports.run` |
| GET | `/api/exports/full` | `exports.run` |
| GET | `/api/exports/{entity}` | `exports.run` |
| GET | `/api/imports` | `imports.manage` |
| POST | `/api/imports` | `imports.manage` |
| GET | `/api/imports/template` | `imports.manage` |
| GET | `/api/imports/{id}` | `imports.manage` |
| POST | `/api/imports/{id}/confirm` | `imports.manage` |
| GET | `/api/imports/{id}/report` | `imports.manage` |
| POST | `/api/imports/{id}/revert` | `imports.manage` |
| POST | `/api/imports/{id}/validate` | `imports.manage` |
| GET | `/api/search` | — |
| GET | `/api/trash` | `trash.manage` |
| POST | `/api/trash/{type}/{id}/purge` | `trash.purge` |
| POST | `/api/trash/{type}/{id}/restore` | `trash.manage` |

### documents

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/documents` | `documents.read` |
| POST | `/api/documents` | `documents.write` |
| DELETE | `/api/documents/{id}` | `documents.delete` |
| GET | `/api/documents/{id}` | `documents.read` |
| PUT | `/api/documents/{id}` | `documents.write` |
| POST | `/api/documents/{id}/archive` | `documents.write` |
| POST | `/api/documents/{id}/link` | `documents.read` |
| POST | `/api/documents/{id}/share` | `documents.share` |
| GET | `/api/documents/{id}/text` | `documents.read` |
| POST | `/api/documents/{id}/versions` | `documents.write` |
| GET | `/api/files/{token}` | — |

### identity

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/access-log` | `audit.read` |
| GET | `/api/audit` | `audit.read` |
| GET | `/api/auth/access-log` | — |
| POST | `/api/auth/login` | — |
| POST | `/api/auth/logout` | — |
| POST | `/api/auth/mfa` | — |
| POST | `/api/auth/mfa/disable` | — |
| POST | `/api/auth/mfa/enable` | — |
| POST | `/api/auth/mfa/setup` | — |
| POST | `/api/auth/password/change` | — |
| POST | `/api/auth/password/forgot` | — |
| POST | `/api/auth/password/reset` | — |
| PUT | `/api/auth/profile` | — |
| GET | `/api/auth/session` | — |
| DELETE | `/api/auth/sessions` | — |
| GET | `/api/auth/sessions` | — |
| DELETE | `/api/auth/sessions/{id}` | — |
| POST | `/api/auth/switch-org` | — |
| POST | `/api/auth/verify-email` | — |
| POST | `/api/auth/verify-email/send` | — |
| GET | `/api/permissions` | `users.manage` |
| GET | `/api/portal-role` | `clients.write` |
| GET | `/api/roles` | `users.manage` |
| PUT | `/api/roles/{id}/permissions` | `users.manage` |
| GET | `/api/settings` | — |
| PUT | `/api/settings` | `settings.manage` |
| GET | `/api/staff` | — |
| GET | `/api/users` | `users.manage` |
| POST | `/api/users/invite` | — |
| PUT | `/api/users/{id}` | `users.manage` |
| POST | `/api/users/{id}/resend` | `users.manage` |

### integrations

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/integrations` | `integrations.manage` |
| PUT | `/api/integrations/whatsapp` | `integrations.manage` |

### portal

| Método | Ruta | Permiso |
|---|---|---|
| POST | `/api/portal/budgets/{id}/decision` | `portal` |
| GET | `/api/portal/budgets/{id}/pdf` | `portal` |
| GET | `/api/portal/cases/{id}` | `portal` |
| GET | `/api/portal/documents` | `portal` |
| POST | `/api/portal/documents` | `portal` |
| POST | `/api/portal/documents/{id}/link` | `portal` |
| GET | `/api/portal/economy` | `portal` |
| GET | `/api/portal/home` | `portal` |
| GET | `/api/portal/invoices/{id}/pdf` | `portal` |
| POST | `/api/portal/letters/{id}/sign` | `portal` |
| POST | `/api/portal/messages` | `portal` |
| GET | `/api/portal/notifications` | `portal` |
| POST | `/api/portal/notifications/read` | `portal` |
| GET | `/api/portal/threads` | `portal` |
| GET | `/api/portal/threads/{id}` | `portal` |

### reports

| Método | Ruta | Permiso |
|---|---|---|
| GET | `/api/dashboard` | — |
| GET | `/api/reports/{kind}` | `reports.read` |
| GET | `/api/reports/{kind}/export` | `reports.read` |
