![Folio, CRM jurídico con inteligencia artificial para despachos](docs/capturas/portada.png)

# Folio

[![Comprobaciones](https://github.com/alvarobenlop/folio/actions/workflows/ci.yml/badge.svg)](https://github.com/alvarobenlop/folio/actions/workflows/ci.yml)

**CRM jurídico con inteligencia artificial para despachos españoles.** Reúne clientes, expedientes, documentos, plazos procesales, agenda, comunicaciones y facturación, con un portal para el cliente y un asistente que propone y nunca ejecuta sin confirmación. Cada despacho está aislado en la propia base de datos.

| Si quiere | Vaya a |
|---|---|
| Conocer el proyecto y probarlo | [Documento del proyecto](docs/ENTREGA.md), también [en PDF](docs/Folio-documento-de-entrega.pdf) |
| Arrancarlo | [En local](#arrancar-en-local) o [con Docker](#con-docker) |
| Entender cómo está hecho | [Arquitectura](docs/ARCHITECTURE.md) y [decisiones](docs/DECISIONS.md) |
| Ver las pruebas | [Informe de pruebas](docs/TEST_REPORT.md), [seguridad](docs/SECURITY_REPORT.md) y [estrés](docs/STRESS_REPORT.md) |

**Tecnología:** Java 21, Spring Boot 4, React 19, TypeScript, PostgreSQL 17 y Docker.

Es una prueba técnica con datos ficticios. No está certificada ni declara cumplir VeriFactu, el ENS ni ninguna otra norma.

| Expediente | Cálculo de un plazo |
|---|---|
| ![Ficha de un expediente](docs/capturas/entrega-expediente.png) | ![Cálculo de un plazo paso a paso](docs/capturas/entrega-plazo.png) |
| **Asistente de IA** | **Portal del cliente** |
| ![Respuesta del asistente con sus fuentes](docs/capturas/entrega-asistente.png) | ![Portal del cliente](docs/capturas/entrega-portal.png) |

## Arrancar en local

Hace falta **JDK 21** y **Node 22 o posterior**. No hace falta Docker ni PostgreSQL: el arranque local usa un PostgreSQL 17 embebido que Maven descarga como dependencia.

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

Abra <http://localhost:8080>. En Linux, macOS o Git Bash también sirve `backend/dev.sh` (`--reset` borra los datos locales antes) y `backend/stop.sh` para parar.

Los datos quedan en `backend/data`, fuera del repositorio. La primera vez se crean tres despachos de demostración.

### Usuarios de demostración

| Usuario | Papel | Despacho |
|---|---|---|
| `marta@almenara.example` | Socia, administradora | Almenara Abogados (y abogada en Levante) |
| `diego@almenara.example`, `lucia@almenara.example` | Abogacía | Almenara |
| `raul@almenara.example` | Administración | Almenara |
| `nora@almenara.example` | Colaboración | Almenara |
| `ines@levante.example`, `pablo@levante.example` | Administración, abogacía | Levante Jurídico |
| `ane@nortelegal.example` | Administración | Norte Legal |
| `cliente@valdemar.example`, `tomas@correo.example` | Portal del cliente | Almenara |

La contraseña es común y solo existe en el arranque local: es el valor por defecto de `DEMO_PASSWORD` en [DevApplication.java](backend/src/test/java/es/folio/DevApplication.java). Se cambia definiendo esa variable antes del primer arranque.

## Configuración

Todo se configura con variables de entorno; [.env.example](.env.example) las lista comentadas. Las imprescindibles fuera de desarrollo son `APP_SECRET_KEY`, `APP_BASE_URL`, las cuatro de la base de datos y `COOKIE_SECURE=true`.

Sin claves externas la aplicación funciona entera, con estas diferencias, que la interfaz indica:

| Servicio | Sin configurar |
|---|---|
| IA (`ANTHROPIC_API_KEY` u `OPENAI_API_KEY` + `OPENAI_MODEL`) | Modo local: consultas, búsqueda y extracción por reglas, sin modelo generativo |
| Correo (`MAIL_MODE=smtp`) | Modo DEMO: los mensajes se guardan en disco y no se envían |
| WhatsApp Business | Desactivado hasta que un administrador introduce sus credenciales de Meta |
| Antivirus (`CLAMAV_HOST`) | Los archivos quedan marcados como «no analizado» |
| Firma electrónica | Siempre simulada en esta versión, y así se muestra |

Autenticación de Claude: en un servidor, `ANTHROPIC_API_KEY`. En su equipo, `ant auth login   # or set ANTHROPIC_API_KEY, ant CLI: https://platform.claude.com/docs/en/cli-sdks-libraries/cli/quickstart`. El modelo por defecto, Claude Opus 5.6, exige que la organización de Anthropic tenga retención de datos de 30 días.

## Pruebas

```powershell
cd backend; .\mvnw.cmd test
```
```powershell
npm test --prefix frontend
```
```powershell
npm run lint --prefix frontend
```
```powershell
npm run contract --prefix frontend
```
```powershell
npm run e2e --prefix frontend
```

El contrato y las E2E necesitan la aplicación arrancada con datos de demostración recientes, y las E2E, además, Microsoft Edge. Abren cientos de pantallas por minuto con las mismas cuentas y superan el límite normal de 600 peticiones por persona, así que hay que arrancarla con uno más alto (`backend/dev.sh` ya lo hace):

```powershell
cd backend; $env:RATE_LIMIT_PER_MINUTE = "6000"; .\mvnw.cmd spring-boot:test-run
```

La carga está en [loadtest](loadtest); los guiones para medir los contenedores, también. Los resultados reales están en [TEST_REPORT.md](docs/TEST_REPORT.md) y [PERFORMANCE_REPORT.md](docs/PERFORMANCE_REPORT.md).

Análisis: `.\mvnw.cmd -Panalysis -DskipTests spotbugs:spotbugs`, `python tools/osv.py`, `python tools/coverage.py` y `npm audit --prefix frontend`.

## Migraciones y datos

Flyway aplica [las migraciones](backend/src/main/resources/db/migration) al arrancar, con el rol propietario; la aplicación usa otro rol sin privilegios. No edite una migración publicada: añada otra. `SEED_DEMO=true` con `DEMO_PASSWORD` crea los datos ficticios solo si la base está vacía.

## Con Docker

Probado con Docker Desktop en Windows ([resultados](docs/DOCKER_REPORT.md)). Dé a Docker 4 GB de memoria como mínimo, y 8 para trabajar: con menos [se atasca](docs/STRESS_REPORT.md#docker-se-quedaba-sin-memoria).

[deploy](deploy) contiene la imagen y una composición con PostgreSQL, un almacén compatible con S3 y ClamAV. Copie la configuración y rellene las contraseñas y `APP_SECRET_KEY`:

```powershell
Copy-Item .env.example .env
```

**Demostración**, con datos ficticios, sin HTTPS y con los correos en un buzón local (<http://localhost:8025>). Defina además `DEMO_PASSWORD` en `.env`:

```powershell
docker compose --env-file .env -f deploy/docker-compose.yml -f deploy/docker-compose.demo.yml up --build -d
```

**Despliegue**, con HTTPS. [Caddy](deploy/Caddyfile) pide y renueva el certificado. Defina `SITE_DOMAIN` en `.env`, con el dominio apuntando a ese servidor y los puertos 80 y 443 abiertos. Para crear el primer despacho, configure el correo (`MAIL_MODE=smtp`) y defina `BOOTSTRAP_ORG_NAME` y `BOOTSTRAP_ADMIN_EMAIL`: esa persona recibe un enlace para activar su cuenta.

```powershell
docker compose --env-file .env -f deploy/docker-compose.yml -f deploy/docker-compose.tls.yml up --build -d
```

Para probarlo en su equipo, use `SITE_DOMAIN=localhost` y `PROXY_BIND=127.0.0.1`: el certificado será propio y el navegador avisará. Si ya tiene un proxy, no añada la capa `tls`.

Las pruebas de navegador también sirven contra los contenedores de demostración, con `RATE_LIMIT_PER_MINUTE=6000` en `.env`:

```powershell
$env:DEMO_PASSWORD = "..."; $env:MAILPIT_URL = "http://127.0.0.1:8025"; npm run e2e --prefix frontend
```

## Con un PostgreSQL externo

Probado con PostgreSQL 17.12, dos roles sin privilegios de superusuario y la base vacía. La migración inicial activa las extensiones `pg_trgm` y `unaccent`, que vienen con PostgreSQL.

1. Como administrador de PostgreSQL, cree los roles y la base. [init-db.sh](deploy/init-db.sh) hace lo mismo dentro de Docker:

   ```sql
   create role folio_owner login password '...';
   create role folio_app login password '...' nosuperuser nobypassrls;
   create database folio owner folio_owner;
   grant connect on database folio to folio_app;
   ```

2. Construya el paquete con la interfaz dentro:

   ```powershell
   npm run build --prefix frontend
   ```
   ```powershell
   New-Item -ItemType Directory -Force backend/src/main/resources/static; Copy-Item -Recurse -Force frontend/dist/* backend/src/main/resources/static
   ```
   ```powershell
   backend\mvnw.cmd -f backend/pom.xml -DskipTests package
   ```

3. Defina las variables de [.env.example](.env.example) en el entorno y arranque. La aplicación crea las tablas:

   ```powershell
   java -jar backend/target/folio-backend-1.0.0.jar
   ```

4. Compruébela. Crea datos de prueba, así que no lo haga en un despacho real; con `--solo-leer` y una referencia no escribe nada:

   ```powershell
   $env:DEMO_PASSWORD = "..."; python tools/smoke.py http://localhost:8080
   ```

## Antes de producción

1. Use la capa `tls`, o su propio proxy con `FORWARD_HEADERS=native`. La aplicación no sirve HTTPS. No use `framework`: dejaría que cualquiera falsease su IP.
2. Guarde `APP_SECRET_KEY` en un gestor de secretos, separada de las copias. Si se pierde, los documentos y los secretos cifrados no se recuperan.
3. No exponga el puerto 8081 (salud y métricas de Prometheus).
4. Una sola réplica: el límite de peticiones vive en memoria y el planificador no se coordina ([decisión 14](docs/DECISIONS.md)).
5. Programe `deploy/backup.sh` y ensaye la restauración ([cómo](docs/BACKUP_RESTORE_REPORT.md#cómo-recuperar)).

## Documentación

| Tema | Documentos |
|---|---|
| Proyecto | [Documento del proyecto](docs/ENTREGA.md) · [Guía de uso](docs/USER_GUIDE.md) · [Guion de la demostración](docs/DEMO.md) |
| Diseño | [Arquitectura](docs/ARCHITECTURE.md) · [Base de datos](docs/DATABASE.md) · [API](docs/API.md) · [Decisiones](docs/DECISIONS.md) · [Interfaz](docs/UI_REVIEW.md) |
| Inteligencia artificial | [IA y MCP](docs/AI.md) · [Herramientas MCP](docs/MCP.md) |
| Pruebas | [Plan](docs/TEST_PLAN.md) · [Informe](docs/TEST_REPORT.md) · [Recorrido completo](docs/E2E_FINAL_REPORT.md) · [Rendimiento](docs/PERFORMANCE_REPORT.md) · [Estrés en Docker](docs/STRESS_REPORT.md) |
| Seguridad y normativa | [Seguridad](docs/SECURITY_REPORT.md) · [Protección de datos](docs/PRIVACY.md) · [Plazos y normativa](docs/LEGAL_COMPLIANCE_REPORT.md) |
| Operación | [Docker](docs/DOCKER_REPORT.md) · [Copias](docs/BACKUP_RESTORE_REPORT.md) |
| Seguimiento | [Lista de entrega](docs/RELEASE_CHECKLIST.md) · [Hoja de ruta](docs/ROADMAP.md) · [Auditoría inicial](docs/PROJECT_AUDIT.md) · [Cambios](docs/reports/CAMBIOS.md) |
