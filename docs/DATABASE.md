# Base de datos

PostgreSQL 17. Las migraciones de Flyway son la única forma de cambiar el esquema; Hibernate solo lo valida.

| Migración | Contenido |
|---|---|
| V1 | Tablas, restricciones, índices y búsqueda |
| V2 | Aislamiento por despacho (RLS), inmutabilidad y privilegios |
| V3 | Festivos oficiales de 2026 y 2027 (BOE-A-2025-21667 y BOE-A-2026-21254) |
| V4 | Reglas de plazos con su precepto, y tipos de IVA e IRPF |
| V5 | Políticas RLS que aprovechan los índices |
| V6 | Texto literal de los preceptos en que se apoyan las reglas de plazos |

## Convenciones

- Clave `uuid`; `org_id` se rellena solo con el despacho de la conexión.
- Las relaciones entre tablas de un despacho usan claves compuestas `(org_id, id)`.
- `deleted_at` marca lo que está en la papelera; los índices parciales lo excluyen.
- Importes en `numeric`, nunca en coma flotante.
- `search` es una columna calculada sin tildes ni mayúsculas, con índice de trigramas.
- `version` evita pisar cambios ajenos.

## Reglas que garantiza el motor

- Cada despacho ve y modifica solo sus filas.
- `audit_log`, `access_log` e `invoice_records` no admiten cambios ni borrados desde la aplicación.
- Una factura emitida y sus líneas no se modifican.
- Un mensaje generado por IA no puede constar como enviado sin aprobación humana.
- Un plazo confirmado identifica a quien lo confirmó.
- La numeración de facturas, presupuestos y expedientes sale de un contador bloqueado por fila: correlativa y sin duplicados.

## Aislamiento por filas (RLS)

- **Dos roles.** El propietario aplica las migraciones. La aplicación entra con `folio_app`, que no es superusuario, no tiene `BYPASSRLS` y no posee ninguna tabla. Por eso las políticas se le aplican siempre y no hace falta `FORCE ROW LEVEL SECURITY`; haría falta si la aplicación entrara como propietaria.
- **Contexto por conexión.** Cada vez que el pool presta una conexión se fijan `app.org_id`, `app.user_id` y `app.system`. Una conexión reutilizada no conserva el despacho anterior: hay una prueba con 600 peticiones simultáneas de dos despachos sobre 6 conexiones.
- **Sin contexto no hay filas.** Olvidar el filtro en una consulta devuelve cero resultados, no los de todos.
- **Registros comunes.** Calendarios, festivos y reglas de plazo sin despacho se leen desde todos y no los puede cambiar ninguno. Esa excepción no abre los registros privados.

## PostgreSQL externo

La aplicación empaquetada nunca usa el PostgreSQL embebido: ese es solo para desarrollo y pruebas. Comprobado el 29 de diciembre de 2026 contra un PostgreSQL 17.12 aparte, con un propietario que no es superusuario:

| Comprobación | Resultado |
|---|---|
| Migraciones V1 a V6 desde una base vacía | 0,36 s |
| Las mismas, de una en una, con 1.500 clientes de tres despachos cargados tras V2 | Contenido idéntico después de cada paso |
| Sin contexto de despacho, con el rol de la aplicación | 0 filas |
| Leer o modificar otro despacho, crear tablas, desactivar RLS o cambiar la auditoría | 0 filas o rechazado |
| Referencia a un registro de otro despacho, incluso en modo de sistema | Rechazada por la clave compuesta |
| 4.000 consultas simultáneas de varios despachos sobre 8 conexiones | Ningún cruce |
| Transacción anulada a medias | No deja rastro |
| 1.500 vectores de 256 dimensiones | Guardarlos, 143 ms. Leerlos, 79 ms de P95. Compararlos, 2,6 ms |
| Base caída con la aplicación en marcha | Responde 503 y deja de darse por disponible. Se recupera sola al volver |

Dentro de Docker, con la misma versión, se han comprobado las migraciones, los papeles y la restauración ([detalle](DOCKER_REPORT.md)). Al migrar sin superusuario aparecen avisos «no privileges were granted» sobre funciones de las extensiones; son inofensivos.

## Límite conocido: índices de texto y RLS

El rol de la aplicación **no puede usar los índices GIN** de texto completo ni de trigramas. PostgreSQL solo aplica antes que la política de aislamiento los operadores que considera seguros frente a fugas, y los de texto no lo están. Las búsquedas recorren las filas del despacho.

Con 20.000 fragmentos cuesta entre 30 y 60 ms. Con diez veces más habrá que decidir entre declarar seguros esos operadores, que exige un superusuario, o una función con permisos propios que repita la comprobación. Ninguna de las dos se ha aplicado porque debilitan o complican el aislamiento.

## Vectores de búsqueda

No se usa `pgvector`: no está en el PostgreSQL embebido. Los vectores se guardan en `document_chunks.embedding`, de tipo `real[]`, que PostgreSQL no sabe comparar.

| Aspecto | Hoy |
|---|---|
| Dimensiones | 256, comprobadas al guardar los de un proveedor externo |
| Modelo | En `embedding_model`. Solo se comparan vectores del mismo modelo |
| Normalización | Los locales se guardan con norma 1. La fórmula del coseno divide por las normas, así que sirve para ambos |
| Algoritmo | Coseno exacto en la aplicación, sin índice aproximado |
| Coste | Lineal: hasta 1.500 fragmentos del expediente o documento elegido. Sin ámbito, solo los 60 mejores del texto completo |
| Memoria | Unos 1 kB por vector: 1,5 MB por consulta en el peor caso |
| Límite | En expedientes de más de 1.500 fragmentos, el resto solo se encuentra por texto |
| Local | Vector **léxico**: reconoce palabras y partes de palabra, no significado |

Para pasar a `pgvector`: instalar la extensión, añadir una columna `vector(256)`, copiar con `embedding::vector`, crear un índice HNSW y cambiar la consulta de `Retriever`. El resto del programa no cambia.

## Diagramas de relaciones

Uno por área. Todas las tablas con `org_id` dependen además de `organizations`; no se dibuja para que se lea.

### Identidad y acceso

```mermaid
erDiagram
  clients ||--o{ memberships : ""
  roles ||--o{ memberships : ""
  roles ||--o{ role_permissions : ""
  users ||--o{ auth_tokens : ""
  users ||--o{ clients : ""
  users ||--o{ memberships : ""
  users ||--o{ sessions : ""
```

### CRM

```mermaid
erDiagram
  clients ||--o{ conflict_checks : ""
  clients ||--o{ contacts : ""
  clients ||--o{ leads : ""
  conflict_checks ||--o{ conflict_matches : ""
  leads ||--o{ lead_events : ""
  users ||--o{ conflict_checks : ""
  users ||--o{ leads : ""
```

### Expedientes

```mermaid
erDiagram
  case_statuses ||--o{ cases : ""
  cases ||--o{ case_activities : ""
  cases ||--o{ case_lawyers : ""
  cases ||--o{ case_parties : ""
  cases ||--o{ case_status_history : ""
  clients ||--o{ cases : ""
  practice_areas ||--o{ cases : ""
  users ||--o{ case_activities : ""
  users ||--o{ case_lawyers : ""
  users ||--o{ case_status_history : ""
  users ||--o{ cases : ""
```

### Documentos

```mermaid
erDiagram
  case_activities ||--o{ activity_documents : ""
  cases ||--o{ documents : ""
  clients ||--o{ documents : ""
  document_versions ||--o{ document_chunks : ""
  documents ||--o{ activity_documents : ""
  documents ||--o{ document_analyses : ""
  documents ||--o{ document_chunks : ""
  documents ||--o{ document_permissions : ""
  documents ||--o{ document_versions : ""
  users ||--o{ document_analyses : ""
  users ||--o{ document_permissions : ""
  users ||--o{ document_versions : ""
  users ||--o{ documents : ""
```

### Plazos, agenda, tareas

```mermaid
erDiagram
  cases ||--o{ appointments : ""
  cases ||--o{ court_notices : ""
  cases ||--o{ deadlines : ""
  cases ||--o{ tasks : ""
  clients ||--o{ appointments : ""
  clients ||--o{ tasks : ""
  deadline_rules ||--o{ deadlines : ""
  documents ||--o{ court_notices : ""
  documents ||--o{ deadlines : ""
  documents ||--o{ task_documents : ""
  holiday_calendars ||--o{ deadlines : ""
  holiday_calendars ||--o{ holidays : ""
  tasks ||--o{ task_collaborators : ""
  tasks ||--o{ task_comments : ""
  tasks ||--o{ task_documents : ""
  users ||--o{ appointments : ""
  users ||--o{ court_notices : ""
  users ||--o{ deadlines : ""
  users ||--o{ notifications : ""
  users ||--o{ task_collaborators : ""
  users ||--o{ task_comments : ""
  users ||--o{ tasks : ""
```

### Comunicaciones

```mermaid
erDiagram
  cases ||--o{ communication_threads : ""
  clients ||--o{ communication_threads : ""
  communication_threads ||--o{ messages : ""
  documents ||--o{ message_documents : ""
  messages ||--o{ message_documents : ""
  users ||--o{ messages : ""
```

### Economía

```mermaid
erDiagram
  budgets ||--o{ budget_lines : ""
  budgets ||--o{ engagement_letters : ""
  budgets ||--o{ invoices : ""
  cases ||--o{ budgets : ""
  cases ||--o{ engagement_letters : ""
  cases ||--o{ expenses : ""
  cases ||--o{ invoices : ""
  cases ||--o{ recurring_fees : ""
  cases ||--o{ retainers : ""
  cases ||--o{ time_entries : ""
  clients ||--o{ budgets : ""
  clients ||--o{ engagement_letters : ""
  clients ||--o{ invoices : ""
  clients ||--o{ recurring_fees : ""
  clients ||--o{ retainers : ""
  documents ||--o{ expenses : ""
  invoices ||--o{ expenses : ""
  invoices ||--o{ invoice_lines : ""
  invoices ||--o{ invoice_records : ""
  invoices ||--o{ payments : ""
  invoices ||--o{ retainer_movements : ""
  invoices ||--o{ time_entries : ""
  retainers ||--o{ retainer_movements : ""
  users ||--o{ expenses : ""
  users ||--o{ invoices : ""
  users ||--o{ payments : ""
  users ||--o{ retainer_movements : ""
  users ||--o{ time_entries : ""
```

### Automatización, integraciones, importación

```mermaid
erDiagram
  automation_rules ||--o{ automation_executions : ""
  import_jobs ||--o{ import_rows : ""
  users ||--o{ automation_rules : ""
  users ||--o{ import_jobs : ""
```

### IA

```mermaid
erDiagram
  ai_conversations ||--o{ ai_messages : ""
  cases ||--o{ ai_conversations : ""
  cases ||--o{ ai_drafts : ""
  cases ||--o{ anonymization_mappings : ""
  documents ||--o{ ai_drafts : ""
  roles ||--o{ ai_tool_permissions : ""
  users ||--o{ ai_actions : ""
  users ||--o{ ai_conversations : ""
  users ||--o{ ai_drafts : ""
  users ||--o{ ai_requests : ""
  users ||--o{ mcp_connections : ""
```

## Tablas

Generado con `python tools/dbdoc.py` a partir de `V1__schema.sql` y `V6__legal_texts.sql`. V6 añade además `provisions text[]` a `deadline_rules`.

### Identidad y acceso

#### organizations

```sql
id uuid primary key default gen_random_uuid()
name text not null
legal_name text
tax_id text
address text
postal_code text
city text
province text
region_code text not null default 'MD'
timezone text not null default 'Europe/Madrid'
phone text
email text
iban text
case_ref_pattern text not null default '{YYYY}/{NNN}'
reminder_days int[] not null default '{3,1,0}'
document_max_mb int not null default 50 check (document_max_mb between 1 and 200)
default_irpf numeric(5,2) not null default 15
invoice_due_days int not null default 30
ai_provider text not null default 'LOCAL'
ai_anonymize boolean not null default true
retention_years int not null default 6
active boolean not null default true
created_at timestamptz not null default now()
```

#### users

```sql
id uuid primary key default gen_random_uuid()
email text not null
password_hash text
full_name text not null
phone text
email_verified_at timestamptz
mfa_enabled boolean not null default false
mfa_secret_enc text
mfa_last_step bigint
recovery_codes text[] not null default '{}'
failed_attempts int not null default 0
locked_until timestamptz
last_login_at timestamptz
created_at timestamptz not null default now()

create unique index ux_users_email on users (lower(email))
```

#### roles

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
code text not null
name text not null
description text

unique (org_id, id)
unique (org_id, code)
```

#### role_permissions

```sql
org_id uuid not null default app_org()
role_id uuid not null
permission text not null

primary key (role_id, permission)
foreign key (org_id, role_id) references roles (org_id, id) on delete cascade
```

#### clients

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
kind text not null check (kind in ('PERSONA_FISICA','PERSONA_JURIDICA','AUTONOMO'))
first_name text
last_name text
legal_name text
display_name text not null generated always as (case when kind = 'PERSONA_JURIDICA' then coalesce(legal_name, '') else trim(coalesce(first_name, '') || ' ' || coalesce(last_name, '')) end) stored
tax_id text
birth_date date
phone text
email text
address text
postal_code text
city text
province text
country text not null default 'España'
status text not null default 'ACTIVO' check (status in ('ACTIVO','INACTIVO','ARCHIVADO'))
since date not null default current_date
source text
responsible_id uuid references users
notes text
comm_preference text not null default 'EMAIL' check (comm_preference in ('EMAIL','TELEFONO','WHATSAPP','PORTAL','POSTAL'))
privacy_informed_at date
marketing_consent boolean not null default false
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid
search text generated always as (f_norm(coalesce(first_name,'')||' '||coalesce(last_name,'')||' '||coalesce(legal_name,'')||' '||coalesce(tax_id,'')||' '||coalesce(email,'')||' '||coalesce(phone,''))) stored

unique (org_id, id)
check (case when kind = 'PERSONA_JURIDICA' then legal_name is not null else first_name is not null end)

create unique index ux_clients_tax on clients (org_id, upper(tax_id)) where tax_id is not null and deleted_at is null
create index ix_clients_list on clients (org_id, status, display_name) where deleted_at is null
create index ix_clients_search on clients using gin (search gin_trgm_ops)
```

#### memberships

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
user_id uuid not null references users
role_id uuid not null
client_id uuid
job_title text
bar_number text
hourly_rate numeric(10,2)
color text not null default '#2f5d9b'
active boolean not null default true
created_at timestamptz not null default now()

unique (org_id, user_id)
foreign key (org_id, role_id) references roles (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)

create index ix_memberships_user on memberships (user_id)
```

#### sessions

```sql
id uuid primary key default gen_random_uuid()
token_hash text not null unique
user_id uuid not null references users on delete cascade
org_id uuid not null references organizations
mfa_pending boolean not null default false
ip text
user_agent text
created_at timestamptz not null default now()
last_seen_at timestamptz not null default now()
expires_at timestamptz not null
revoked_at timestamptz

create index ix_sessions_user on sessions (user_id) where revoked_at is null
```

#### auth_tokens

```sql
id uuid primary key default gen_random_uuid()
kind text not null check (kind in ('INVITACION','RECUPERACION','VERIFICACION'))
token_hash text not null unique
user_id uuid not null references users on delete cascade
org_id uuid references organizations
expires_at timestamptz not null
used_at timestamptz
created_at timestamptz not null default now()
```

#### access_log

```sql
id bigint generated always as identity primary key
org_id uuid references organizations
user_id uuid
email text not null
event text not null
success boolean not null
ip text
user_agent text
at timestamptz not null default now()

create index ix_access_log on access_log (org_id, at desc)
```

### CRM

#### contacts

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
client_id uuid
kind text not null check (kind in ('REPRESENTANTE','CONTACTO','PROFESIONAL','EMPRESA_VINCULADA'))
name text not null
tax_id text
email text
phone text
company text
position text
notes text
created_at timestamptz not null default now()
created_by uuid
deleted_at timestamptz
deleted_by uuid
search text generated always as (f_norm(name||' '||coalesce(tax_id,'')||' '||coalesce(company,'')||' '||coalesce(email,''))) stored

unique (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)

create index ix_contacts_client on contacts (org_id, client_id)
create index ix_contacts_search on contacts using gin (search gin_trgm_ops)
```

#### leads

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
name text not null
tax_id text
email text
phone text
source text
area text
matter text
status text not null default 'NUEVO' check (status in ('NUEVO','PENDIENTE_CONTACTAR','PRIMERA_CONSULTA','REUNION_PROGRAMADA','PRESUPUESTO_ENVIADO','PENDIENTE_ACEPTACION','CONVERTIDO','NO_INTERESADO','CERRADO'))
estimated_value numeric(14,2)
next_action text
follow_up_on date
responsible_id uuid references users
notes text
client_id uuid
converted_at timestamptz
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid

unique (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)

create index ix_leads on leads (org_id, status, follow_up_on) where deleted_at is null
```

#### lead_events

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
lead_id uuid not null
note text not null
created_by uuid default app_user()
created_at timestamptz not null default now()

foreign key (org_id, lead_id) references leads (org_id, id)

create index ix_lead_events on lead_events (org_id, lead_id, created_at desc)
```

#### conflict_checks

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
context text not null check (context in ('CLIENTE','EXPEDIENTE','CONSULTA'))
subject text not null
terms text[] not null
status text not null check (status in ('SIN_COINCIDENCIAS','PENDIENTE','AUTORIZADO','RECHAZADO'))
client_id uuid
case_id uuid
decision_notes text
decided_by uuid references users
decided_at timestamptz
created_by uuid default app_user()
created_at timestamptz not null default now()

unique (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)

create index ix_conflict_checks on conflict_checks (org_id, status, created_at desc)
```

#### conflict_matches

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
check_id uuid not null
term text not null
source_type text not null
source_id uuid
matched_name text not null
matched_tax_id text
relation text not null
exact boolean not null
score numeric(4,3) not null

foreign key (org_id, check_id) references conflict_checks (org_id, id) on delete cascade

create index ix_conflict_matches on conflict_matches (org_id, check_id)
```

### Expedientes

#### practice_areas

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
name text not null
color text not null default '#5b6b7f'
position int not null default 0
active boolean not null default true

unique (org_id, id)
unique (org_id, name)
```

#### case_statuses

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
name text not null
category text not null check (category in ('PREVIO','ABIERTO','CERRADO'))
position int not null default 0
active boolean not null default true

unique (org_id, id)
unique (org_id, name)
```

#### case_counters

```sql
org_id uuid not null default app_org() references organizations
year int not null
last_number int not null

primary key (org_id, year)
```

#### cases

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
year int not null
number int not null
reference text not null
title text not null
client_id uuid not null
area_id uuid not null
procedure_type text
jurisdiction text
status_id uuid not null
phase text
court text
judicial_district text
court_number text
nig text
opened_on date not null
closed_on date
responsible_id uuid not null references users
fee_type text not null default 'FIJO' check (fee_type in ('FIJO','HORAS','IGUALA','CUOTA'))
agreed_fee numeric(14,2)
description text
notes text
portal_visible boolean not null default false
portal_status text
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid
search text generated always as (f_norm(reference||' '||title||' '||coalesce(court_number,'')||' '||coalesce(nig,'')||' '||coalesce(court,'')||' '||coalesce(procedure_type,''))) stored

unique (org_id, id)
unique (org_id, reference)
unique (org_id, year, number)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, area_id) references practice_areas (org_id, id)
foreign key (org_id, status_id) references case_statuses (org_id, id)
check (closed_on is null or closed_on >= opened_on)

create index ix_cases_list on cases (org_id, opened_on desc) where deleted_at is null
create index ix_cases_client on cases (org_id, client_id)
create index ix_cases_status on cases (org_id, status_id) where deleted_at is null
create index ix_cases_responsible on cases (org_id, responsible_id) where deleted_at is null
create index ix_cases_search on cases using gin (search gin_trgm_ops)
```

#### case_lawyers

```sql
org_id uuid not null default app_org()
case_id uuid not null
user_id uuid not null references users
role text not null default 'COLABORADOR'

primary key (case_id, user_id)
foreign key (org_id, case_id) references cases (org_id, id) on delete cascade

create index ix_case_lawyers_user on case_lawyers (org_id, user_id, case_id)
```

#### case_parties

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
case_id uuid not null
kind text not null check (kind in ('CONTRARIO','ABOGADO_CONTRARIO','PROCURADOR','REPRESENTANTE','CODEMANDADO','PERITO','TESTIGO','ORGANISMO','OTRO'))
name text not null
tax_id text
email text
phone text
represents text
notes text
created_at timestamptz not null default now()
search text generated always as (f_norm(name||' '||coalesce(tax_id,''))) stored

foreign key (org_id, case_id) references cases (org_id, id)

create index ix_case_parties on case_parties (org_id, case_id)
create index ix_case_parties_search on case_parties using gin (search gin_trgm_ops)
```

#### case_activities

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
case_id uuid not null
type text not null check (type in ('LLAMADA','REUNION','CORREO','NOTIFICACION','PRESENTACION','RESOLUCION','ESCRITO','CONSULTA','GESTION','INTERNA','CAMBIO_ESTADO'))
occurred_at timestamptz not null
title text not null
description text
user_id uuid references users
visibility text not null default 'INTERNA' check (visibility in ('INTERNA','CLIENTE'))
origin text not null default 'WEB'
idempotency_key text
created_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid
tsv tsvector generated always as (to_tsvector('public.es_unaccent'::regconfig, title||' '||coalesce(description,''))) stored

unique (org_id, id)
unique (org_id, idempotency_key)
foreign key (org_id, case_id) references cases (org_id, id)

create index ix_activities on case_activities (org_id, case_id, occurred_at desc) where deleted_at is null
create index ix_activities_recent on case_activities (org_id, occurred_at desc) where deleted_at is null
create index ix_activities_tsv on case_activities using gin (tsv)
```

#### case_status_history

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
case_id uuid not null
from_status text
to_status text not null
note text
changed_by uuid references users
changed_at timestamptz not null default now()

foreign key (org_id, case_id) references cases (org_id, id)

create index ix_status_history on case_status_history (org_id, case_id, changed_at)
```

### Documentos

#### documents

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
client_id uuid
case_id uuid
name text not null
category text not null check (category in ('CONTRATO','DEMANDA','CONTESTACION','SENTENCIA','NOTIFICACION','PODER','DOC_CLIENTE','FACTURA','PRESUPUESTO','ESCRITO','PRUEBA','OTRO'))
tags text[] not null default '{}'
visibility text not null default 'INTERNO' check (visibility in ('INTERNO','COMPARTIDO','RESTRINGIDO'))
status text not null default 'ACTIVO' check (status in ('ACTIVO','ARCHIVADO'))
current_version int not null default 1
source text not null default 'SUBIDA' check (source in ('SUBIDA','PORTAL','GENERADO','NOTIFICACION'))
shared_at timestamptz
shared_by uuid
version int not null default 0
created_at timestamptz not null default now()
created_by uuid references users
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid
search text generated always as (f_norm(name)) stored

unique (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)

create index ix_documents_case on documents (org_id, case_id, created_at desc) where deleted_at is null
create index ix_documents_client on documents (org_id, client_id) where deleted_at is null
create index ix_documents_list on documents (org_id, created_at desc) where deleted_at is null
create index ix_documents_search on documents using gin (search gin_trgm_ops)
```

#### document_versions

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
document_id uuid not null
version_no int not null
storage_key text not null unique
file_name text not null
mime text not null
size_bytes bigint not null
sha256 text not null
scan_status text not null check (scan_status in ('LIMPIO','NO_ANALIZADO'))
text_status text not null default 'PENDIENTE' check (text_status in ('PENDIENTE','PROCESANDO','COMPLETADO','SIN_TEXTO','ERROR'))
text_method text
page_count int
ocr_confidence numeric(5,2)
text_error text
text_validated_by uuid
text_validated_at timestamptz
created_by uuid references users
created_at timestamptz not null default now()

unique (org_id, id)
unique (document_id, version_no)
foreign key (org_id, document_id) references documents (org_id, id) on delete cascade

create index ix_doc_versions_pending on document_versions (created_at) where text_status = 'PENDIENTE'
```

#### document_permissions

```sql
org_id uuid not null default app_org()
document_id uuid not null
user_id uuid not null references users

primary key (document_id, user_id)
foreign key (org_id, document_id) references documents (org_id, id) on delete cascade
```

#### activity_documents

```sql
org_id uuid not null default app_org()
activity_id uuid not null
document_id uuid not null

primary key (activity_id, document_id)
foreign key (org_id, activity_id) references case_activities (org_id, id) on delete cascade
foreign key (org_id, document_id) references documents (org_id, id) on delete cascade
```

#### document_chunks

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
document_id uuid not null
version_id uuid not null
page int not null
ordinal int not null
content text not null
embedding real[]
embedding_model text
tsv tsvector generated always as (to_tsvector('public.es_unaccent'::regconfig, content)) stored

foreign key (org_id, document_id) references documents (org_id, id) on delete cascade
foreign key (org_id, version_id) references document_versions (org_id, id) on delete cascade

create index ix_chunks_doc on document_chunks (org_id, document_id, ordinal)
create index ix_chunks_tsv on document_chunks using gin (tsv)
```

#### document_analyses

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
document_id uuid not null
version_id uuid not null
provider text not null
model text not null
anonymized boolean not null
result jsonb not null
status text not null default 'PROPUESTO' check (status in ('PROPUESTO','APLICADO','DESCARTADO'))
reviewed_by uuid references users
reviewed_at timestamptz
created_by uuid default app_user()
created_at timestamptz not null default now()

foreign key (org_id, document_id) references documents (org_id, id) on delete cascade

create index ix_analyses on document_analyses (org_id, document_id, created_at desc)
```

### Plazos, agenda, tareas

#### holiday_calendars

```sql
id uuid primary key default gen_random_uuid()
org_id uuid references organizations
scope text not null check (scope in ('NACIONAL','AUTONOMICO','LOCAL'))
region_code text
name text not null
source text not null
source_url text
years int[] not null default '{}'
verified_on date
```

#### holidays

```sql
id uuid primary key default gen_random_uuid()
org_id uuid
calendar_id uuid not null references holiday_calendars on delete cascade
day date not null
name text not null

unique (calendar_id, day)
```

#### deadline_rules

```sql
id uuid primary key default gen_random_uuid()
org_id uuid references organizations
code text not null
name text not null
jurisdiction text not null
quantity int not null check (quantity > 0)
unit text not null check (unit in ('DIAS_HABILES','DIAS_NATURALES','MESES','ANIOS'))
august_excluded boolean not null
christmas_excluded boolean not null
weekends_excluded boolean not null default true
grace_next_day boolean not null
legal_basis text not null
source_url text
notes text
active boolean not null default true
verified_on date

create unique index ux_rules on deadline_rules (coalesce(org_id, '00000000-0000-0000-0000-000000000000'), code)
```

#### deadlines

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
case_id uuid not null
title text not null
rule_id uuid references deadline_rules
notified_on date
starts_on date
quantity int
unit text
computed_due_on date
due_on date not null
grace_until timestamptz
court text
region_code text
local_calendar_id uuid references holiday_calendars
responsible_id uuid not null references users
status text not null default 'PROPUESTO' check (status in ('PROPUESTO','CONFIRMADO','CUMPLIDO','CANCELADO'))
origin text not null default 'MANUAL' check (origin in ('MANUAL','CALCULADORA','IA','NOTIFICACION'))
notes text
source_document_id uuid
calculation jsonb
confirmed_by uuid references users
confirmed_at timestamptz
completed_at timestamptz
completed_by uuid
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid

unique (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
foreign key (org_id, source_document_id) references documents (org_id, id)
check (status not in ('CONFIRMADO','CUMPLIDO') or confirmed_by is not null)

create index ix_deadlines_due on deadlines (org_id, due_on) where deleted_at is null and status in ('PROPUESTO','CONFIRMADO')
create index ix_deadlines_case on deadlines (org_id, case_id)
```

#### appointments

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
title text not null
type text not null check (type in ('SENALAMIENTO','VISTA','REUNION','LLAMADA','PRESENTACION','OTRO'))
starts_at timestamptz not null
ends_at timestamptz not null
location text
case_id uuid
client_id uuid
user_id uuid not null references users
notes text
visible_to_client boolean not null default false
status text not null default 'PROGRAMADA' check (status in ('PROGRAMADA','REALIZADA','CANCELADA'))
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid

unique (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)
check (ends_at >= starts_at)

create index ix_appointments on appointments (org_id, starts_at) where deleted_at is null
```

#### tasks

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
title text not null
description text
case_id uuid
client_id uuid
assignee_id uuid references users
priority text not null default 'MEDIA' check (priority in ('BAJA','MEDIA','ALTA','URGENTE'))
status text not null default 'PENDIENTE' check (status in ('PENDIENTE','EN_CURSO','EN_REVISION','BLOQUEADA','COMPLETADA','CANCELADA'))
due_on date
completed_at timestamptz
origin text not null default 'WEB'
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid
search text generated always as (f_norm(title)) stored

unique (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)

create index ix_tasks_assignee on tasks (org_id, assignee_id, status, due_on) where deleted_at is null
create index ix_tasks_case on tasks (org_id, case_id) where deleted_at is null
create index ix_tasks_due on tasks (org_id, due_on) where deleted_at is null
create index ix_tasks_search on tasks using gin (search gin_trgm_ops)
```

#### task_collaborators

```sql
org_id uuid not null default app_org()
task_id uuid not null
user_id uuid not null references users

primary key (task_id, user_id)
foreign key (org_id, task_id) references tasks (org_id, id) on delete cascade
```

#### task_comments

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
task_id uuid not null
body text not null
created_by uuid default app_user() references users
created_at timestamptz not null default now()

foreign key (org_id, task_id) references tasks (org_id, id) on delete cascade

create index ix_task_comments on task_comments (org_id, task_id, created_at)
```

#### task_documents

```sql
org_id uuid not null default app_org()
task_id uuid not null
document_id uuid not null

primary key (task_id, document_id)
foreign key (org_id, task_id) references tasks (org_id, id) on delete cascade
foreign key (org_id, document_id) references documents (org_id, id) on delete cascade
```

#### notifications

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
user_id uuid not null references users
type text not null
title text not null
body text
link text
dedupe_key text not null
read_at timestamptz
created_at timestamptz not null default now()

unique (org_id, user_id, dedupe_key)

create index ix_notifications on notifications (org_id, user_id, created_at desc)
```

#### court_notices

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
batch_id uuid not null
document_id uuid not null
status text not null default 'PENDIENTE' check (status in ('PENDIENTE','CONFIRMADA','DESCARTADA'))
received_on date not null
extraction jsonb not null default '{}'
suggested_case_id uuid
case_id uuid
reviewed_by uuid references users
reviewed_at timestamptz
created_by uuid default app_user()
created_at timestamptz not null default now()

foreign key (org_id, document_id) references documents (org_id, id)
foreign key (org_id, suggested_case_id) references cases (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)

create index ix_notices on court_notices (org_id, status, created_at desc)
```

### Comunicaciones

#### communication_threads

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
channel text not null check (channel in ('EMAIL','WHATSAPP','PORTAL','INTERNO'))
subject text not null
client_id uuid
case_id uuid
status text not null default 'ABIERTO' check (status in ('ABIERTO','CERRADO'))
awaiting_reply boolean not null default false
last_message_at timestamptz not null default now()
created_by uuid default app_user()
created_at timestamptz not null default now()

unique (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)

create index ix_threads on communication_threads (org_id, last_message_at desc)
```

#### messages

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
thread_id uuid not null
direction text not null check (direction in ('ENTRANTE','SALIENTE','INTERNO'))
author_id uuid references users
recipient text
body text not null
status text not null check (status in ('BORRADOR','ENVIADO','SIMULADO','RECIBIDO','ERROR'))
ai_generated boolean not null default false
approved_by uuid references users
approved_at timestamptz
sent_at timestamptz
error text
idempotency_key text
created_at timestamptz not null default now()
tsv tsvector generated always as (to_tsvector('public.es_unaccent'::regconfig, body)) stored

unique (org_id, id)
unique (org_id, idempotency_key)
foreign key (org_id, thread_id) references communication_threads (org_id, id)
check (not ai_generated or status = 'BORRADOR' or approved_by is not null)

create index ix_messages on messages (org_id, thread_id, created_at)
create index ix_messages_tsv on messages using gin (tsv)
```

#### message_documents

```sql
org_id uuid not null default app_org()
message_id uuid not null
document_id uuid not null

primary key (message_id, document_id)
foreign key (org_id, message_id) references messages (org_id, id) on delete cascade
foreign key (org_id, document_id) references documents (org_id, id) on delete cascade
```

### Economía

#### tax_settings

```sql
id uuid primary key default gen_random_uuid()
kind text not null check (kind in ('IVA','IRPF'))
name text not null
rate numeric(5,2) not null
valid_from date not null
valid_to date
legal_basis text not null
is_default boolean not null default false
```

#### document_templates

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
kind text not null check (kind in ('HOJA_ENCARGO','COMUNICACION','REQUERIMIENTO','ESCRITO_TRAMITE','INFORME','ACEPTACION'))
name text not null
body text not null
updated_at timestamptz not null default now()

unique (org_id, kind, name)
```

#### number_counters

```sql
org_id uuid not null default app_org() references organizations
scope text not null
year int not null
last_number int not null

primary key (org_id, scope, year)
```

#### budgets

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
number text not null
client_id uuid not null
case_id uuid
title text not null
description text
issue_date date not null
valid_until date not null
payment_terms text
conditions text
status text not null default 'BORRADOR' check (status in ('BORRADOR','ENVIADO','ACEPTADO','RECHAZADO','CADUCADO'))
irpf_rate numeric(5,2) not null default 0
subtotal numeric(14,2) not null default 0
vat_amount numeric(14,2) not null default 0
irpf_amount numeric(14,2) not null default 0
disbursements numeric(14,2) not null default 0
total numeric(14,2) not null default 0
decided_at timestamptz
decided_by_name text
sent_at timestamptz
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid

unique (org_id, id)
unique (org_id, number)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)

create index ix_budgets on budgets (org_id, issue_date desc) where deleted_at is null
create index ix_budgets_case on budgets (org_id, case_id)
```

#### budget_lines

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
budget_id uuid not null
position int not null
kind text not null check (kind in ('HONORARIOS','GASTO','SUPLIDO'))
description text not null
quantity numeric(12,2) not null check (quantity > 0)
unit_price numeric(14,2) not null
discount_pct numeric(5,2) not null default 0 check (discount_pct between 0 and 100)
vat_rate numeric(5,2) not null
base numeric(14,2) not null
vat numeric(14,2) not null

foreign key (org_id, budget_id) references budgets (org_id, id) on delete cascade

create index ix_budget_lines on budget_lines (org_id, budget_id, position)
```

#### engagement_letters

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
budget_id uuid
client_id uuid not null
case_id uuid
title text not null
body text not null
status text not null default 'BORRADOR' check (status in ('BORRADOR','PENDIENTE_FIRMA','FIRMADA','RECHAZADA'))
signature_mode text
signer_name text
signed_at timestamptz
evidence jsonb
created_by uuid default app_user()
created_at timestamptz not null default now()

unique (org_id, id)
unique (org_id, budget_id)
foreign key (org_id, budget_id) references budgets (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
```

#### invoices

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
series text not null
year int
number int
full_number text
type text not null default 'F1' check (type in ('F1','R1','R4'))
client_id uuid not null
case_id uuid
budget_id uuid
issue_date date
due_date date
status text not null default 'BORRADOR' check (status in ('BORRADOR','EMITIDA','PARCIAL','PAGADA','RECTIFICADA'))
payment_method text not null default 'TRANSFERENCIA'
customer_name text
customer_tax_id text
customer_address text
issuer_name text
issuer_tax_id text
issuer_address text
irpf_rate numeric(5,2) not null default 0
subtotal numeric(14,2) not null default 0
vat_amount numeric(14,2) not null default 0
irpf_amount numeric(14,2) not null default 0
disbursements numeric(14,2) not null default 0
total numeric(14,2) not null default 0
paid_amount numeric(14,2) not null default 0
notes text
rectifies_id uuid
rectification_reason text
issued_at timestamptz
issued_by uuid references users
version int not null default 0
created_at timestamptz not null default now()
created_by uuid
updated_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid

unique (org_id, id)
unique (org_id, series, year, number)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
foreign key (org_id, budget_id) references budgets (org_id, id)
foreign key (org_id, rectifies_id) references invoices (org_id, id)
check (status = 'BORRADOR' or (number is not null and issue_date is not null and customer_name is not null))
check (status = 'BORRADOR' or deleted_at is null)

create index ix_invoices on invoices (org_id, issue_date desc nulls first) where deleted_at is null
create index ix_invoices_client on invoices (org_id, client_id)
create index ix_invoices_case on invoices (org_id, case_id)
create index ix_invoices_due on invoices (org_id, due_date) where status in ('EMITIDA','PARCIAL')
create unique index ux_invoice_rectified_once on invoices (org_id, rectifies_id) where rectifies_id is not null and deleted_at is null
create unique index ux_invoice_budget on invoices (org_id, budget_id) where budget_id is not null and deleted_at is null
```

#### invoice_lines

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
invoice_id uuid not null
position int not null
kind text not null check (kind in ('HONORARIOS','GASTO','SUPLIDO'))
description text not null
quantity numeric(12,2) not null
unit_price numeric(14,2) not null
discount_pct numeric(5,2) not null default 0 check (discount_pct between 0 and 100)
vat_rate numeric(5,2) not null
base numeric(14,2) not null
vat numeric(14,2) not null

foreign key (org_id, invoice_id) references invoices (org_id, id) on delete cascade

create index ix_invoice_lines on invoice_lines (org_id, invoice_id, position)
```

#### invoice_records

```sql
org_id uuid not null default app_org() references organizations
seq bigint not null
invoice_id uuid not null
record_type text not null check (record_type in ('ALTA'))
payload text not null
prev_hash text not null
hash text not null
generated_at timestamptz not null

primary key (org_id, seq)
unique (org_id, invoice_id, record_type)
foreign key (org_id, invoice_id) references invoices (org_id, id)
```

#### payments

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
invoice_id uuid not null
amount numeric(14,2) not null check (amount > 0)
paid_on date not null
method text not null check (method in ('TRANSFERENCIA','EFECTIVO','TARJETA','DOMICILIACION','PROVISION','OTRO'))
reference text
idempotency_key text not null
created_by uuid default app_user() references users
created_at timestamptz not null default now()

unique (org_id, idempotency_key)
foreign key (org_id, invoice_id) references invoices (org_id, id)

create index ix_payments on payments (org_id, invoice_id)
create index ix_payments_date on payments (org_id, paid_on)
```

#### retainers

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
client_id uuid not null
case_id uuid not null
concept text not null
requested_amount numeric(14,2) not null check (requested_amount > 0)
requested_on date not null default current_date
cancelled_at timestamptz
created_by uuid default app_user()
created_at timestamptz not null default now()

unique (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)

create index ix_retainers on retainers (org_id, case_id)
```

#### retainer_movements

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
retainer_id uuid not null
kind text not null check (kind in ('COBRO','APLICACION_FACTURA','APLICACION_SUPLIDO','DEVOLUCION'))
amount numeric(14,2) not null check (amount > 0)
moved_on date not null default current_date
invoice_id uuid
note text
idempotency_key text not null
created_by uuid default app_user() references users
created_at timestamptz not null default now()

unique (org_id, idempotency_key)
foreign key (org_id, retainer_id) references retainers (org_id, id)
foreign key (org_id, invoice_id) references invoices (org_id, id)

create index ix_retainer_mov on retainer_movements (org_id, retainer_id)
```

#### time_entries

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
case_id uuid not null
user_id uuid not null references users
worked_on date not null
minutes int not null check (minutes between 1 and 1440)
activity_type text not null
description text
rate numeric(10,2) not null
amount numeric(14,2) not null
billable boolean not null default true
invoice_id uuid
created_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid

unique (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
foreign key (org_id, invoice_id) references invoices (org_id, id)

create index ix_time_case on time_entries (org_id, case_id) where deleted_at is null
create index ix_time_user on time_entries (org_id, user_id, worked_on)
```

#### expenses

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
case_id uuid not null
kind text not null check (kind in ('TASA','DESPLAZAMIENTO','NOTARIO','PROCURADOR','PERITO','OTRO'))
treatment text not null check (treatment in ('GASTO','SUPLIDO'))
description text not null
incurred_on date not null
amount numeric(14,2) not null check (amount > 0)
vat_rate numeric(5,2) not null default 0
document_id uuid
billable boolean not null default true
invoice_id uuid
created_by uuid default app_user() references users
created_at timestamptz not null default now()
deleted_at timestamptz
deleted_by uuid

unique (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
foreign key (org_id, document_id) references documents (org_id, id)
foreign key (org_id, invoice_id) references invoices (org_id, id)

create index ix_expenses_case on expenses (org_id, case_id) where deleted_at is null
```

#### recurring_fees

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
client_id uuid not null
case_id uuid
name text not null
amount numeric(14,2) not null check (amount > 0)
period text not null check (period in ('MENSUAL','TRIMESTRAL','ANUAL'))
next_invoice_on date not null
vat_rate numeric(5,2) not null default 21
active boolean not null default true
created_at timestamptz not null default now()

unique (org_id, id)
foreign key (org_id, client_id) references clients (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)
```

### Automatización, integraciones, importación

#### automation_rules

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
name text not null
event text not null
conditions jsonb not null default '[]'
actions jsonb not null
active boolean not null default true
owner_id uuid references users
created_at timestamptz not null default now()

unique (org_id, id)

create index ix_rules_event on automation_rules (org_id, event) where active
```

#### automation_executions

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
rule_id uuid not null
event_key text not null
status text not null check (status in ('EN_CURSO','OK','OMITIDA','ERROR'))
detail text
created_at timestamptz not null default now()

unique (rule_id, event_key)
foreign key (org_id, rule_id) references automation_rules (org_id, id) on delete cascade

create index ix_executions on automation_executions (org_id, created_at desc)
```

#### integrations

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
provider text not null
enabled boolean not null default false
settings jsonb not null default '{}'
secret_enc text
last_error text
last_used_at timestamptz
updated_by uuid
updated_at timestamptz not null default now()

unique (org_id, provider)
```

#### import_jobs

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
entity text not null check (entity in ('CLIENTES','CONTACTOS','EXPEDIENTES'))
file_name text not null
headers text[] not null
mapping jsonb not null default '{}'
status text not null default 'SUBIDO' check (status in ('SUBIDO','VALIDADO','IMPORTADO','REVERTIDO'))
total int not null default 0
valid int not null default 0
invalid int not null default 0
duplicates int not null default 0
imported int not null default 0
created_by uuid default app_user() references users
created_at timestamptz not null default now()
finished_at timestamptz

unique (org_id, id)
```

#### import_rows

```sql
org_id uuid not null default app_org()
job_id uuid not null
row_no int not null
data jsonb not null
errors text[] not null default '{}'
duplicate boolean not null default false
entity_id uuid

primary key (job_id, row_no)
foreign key (org_id, job_id) references import_jobs (org_id, id) on delete cascade
```

### IA

#### ai_conversations

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
user_id uuid not null references users
case_id uuid
title text not null
created_at timestamptz not null default now()

unique (org_id, id)
foreign key (org_id, case_id) references cases (org_id, id)

create index ix_ai_conv on ai_conversations (org_id, user_id, created_at desc)
```

#### ai_messages

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org()
conversation_id uuid not null
role text not null check (role in ('USUARIO','ASISTENTE'))
content text not null
sources jsonb not null default '[]'
tools jsonb not null default '[]'
created_at timestamptz not null default now()

foreign key (org_id, conversation_id) references ai_conversations (org_id, id) on delete cascade

create index ix_ai_messages on ai_messages (org_id, conversation_id, created_at)
```

#### ai_requests

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
user_id uuid default app_user() references users
origin text not null
provider text not null
model text not null
action text not null
tool text
case_id uuid
status text not null
anonymized boolean not null default false
replaced_items int not null default 0
input_tokens int
output_tokens int
duration_ms int
confirmation text
error text
created_at timestamptz not null default now()

create index ix_ai_requests on ai_requests (org_id, created_at desc)
```

#### ai_actions

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
user_id uuid not null default app_user() references users
origin text not null check (origin in ('ASISTENTE','MCP'))
tool text not null
args jsonb not null
summary text not null
status text not null default 'PENDIENTE' check (status in ('PENDIENTE','EJECUTADA','RECHAZADA','CADUCADA','ERROR'))
result text
decided_at timestamptz
expires_at timestamptz not null
created_at timestamptz not null default now()

create index ix_ai_actions on ai_actions (org_id, user_id, status)
```

#### ai_drafts

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
case_id uuid not null
kind text not null
title text not null
content text not null
status text not null default 'BORRADOR' check (status in ('BORRADOR','APROBADO','DESCARTADO'))
provider text not null
model text not null
anonymized boolean not null
document_id uuid
created_by uuid default app_user() references users
created_at timestamptz not null default now()
reviewed_by uuid references users
reviewed_at timestamptz

foreign key (org_id, case_id) references cases (org_id, id)
foreign key (org_id, document_id) references documents (org_id, id)

create index ix_ai_drafts on ai_drafts (org_id, case_id, created_at desc)
```

#### anonymization_mappings

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
case_id uuid not null
token text not null
kind text not null
value_enc text not null
value_hmac text not null
created_at timestamptz not null default now()

unique (org_id, case_id, value_hmac)
unique (org_id, case_id, token)
foreign key (org_id, case_id) references cases (org_id, id)
```

#### ai_tool_permissions

```sql
org_id uuid not null default app_org()
role_id uuid not null
tool text not null
allowed boolean not null

primary key (role_id, tool)
foreign key (org_id, role_id) references roles (org_id, id) on delete cascade
```

#### mcp_connections

```sql
id uuid primary key default gen_random_uuid()
org_id uuid not null default app_org() references organizations
user_id uuid not null default app_user() references users
name text not null
token_hash text not null unique
token_hint text not null
can_write boolean not null default false
expires_at timestamptz not null
last_used_at timestamptz
revoked_at timestamptz
created_at timestamptz not null default now()
```

#### audit_log

```sql
id bigint generated always as identity primary key
org_id uuid not null default app_org() references organizations
user_id uuid
user_name text
action text not null
entity_type text not null
entity_id uuid
summary text not null
changes jsonb
origin text not null default 'WEB'
ip text
at timestamptz not null default now()

create index ix_audit on audit_log (org_id, at desc)
create index ix_audit_entity on audit_log (org_id, entity_type, entity_id, at desc)
```

### Normativa

#### legal_provisions

```sql
law text not null
article text not null
valid_from date not null
amended_by text not null
url text not null
consulted_on date not null
body text not null

primary key (law, article)
```
