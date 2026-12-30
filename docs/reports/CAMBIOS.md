# Cambios de esta entrega

Recuento del 30 de diciembre de 2026. El repositorio **no tiene ningún commit**: los 363 archivos están sin confirmar y ninguno se ha descartado. Como no hay versión anterior con la que comparar, «modificado» y «nuevo» se han deducido de las fechas y del historial de trabajo, tomando como inicio las 21:28 del 28 de diciembre.

La cifra de «92 archivos modificados» que figuraba en el encargo no corresponde a ningún recuento de Git.

| Categoría | Archivos | Modificados | Nuevos |
|---|---|---|---|
| Capturas | 22 | 12 | 10 |
| Carga y sus datos | 64 | 5 | 55 |
| Configuración | 20 | 8 | 3 |
| Datos de demostración | 1 | 1 | 0 |
| Docker y despliegue | 9 | 5 | 4 |
| Documentación | 30 | 12 | 18 |
| Gestión documental | 10 | 2 | 0 |
| Guiones y herramientas | 15 | 4 | 4 |
| Inteligencia artificial | 16 | 10 | 2 |
| Interfaz | 38 | 21 | 2 |
| Normativa y festivos | 5 | 0 | 5 |
| Pruebas | 45 | 17 | 20 |
| SQL y migraciones | 6 | 0 | 1 |
| Seguridad y acceso | 15 | 5 | 1 |
| Servidor, lo demás | 67 | 29 | 0 |
| **Total** | **363** | **131** | **125** |

Todos los modificados pasaron la compilación, las pruebas o la revisión de su documento.

## Migraciones

`V6__legal_texts.sql` es la única nueva. De V1 a V5 no se ha tocado ninguna.

## Modificados

**Capturas**: `docs/capturas/agenda.png`, `docs/capturas/asistente.png`, `docs/capturas/auditoria.png`, `docs/capturas/bitacora.png`, `docs/capturas/clientes.png`, `docs/capturas/conflictos.png`, `docs/capturas/documentos.png`, `docs/capturas/expedientes.png`, `docs/capturas/facturacion.png`, `docs/capturas/plazos.png`, `docs/capturas/portal.png`, `docs/capturas/tareas.png`

**Carga y sus datos**: `docs/performance/originales/A.txt`, `docs/performance/originales/E.txt`, `docs/performance/originales/corta-antes.txt`, `docs/performance/originales/corta-despues.txt`, `loadtest/src/test/java/folio/FolioSimulation.java`

**Configuración**: `.env.example`, `.gitignore`, `backend/src/main/resources/application.yml`, `frontend/package-lock.json`, `frontend/package.json`, `frontend/playwright.config.ts`, `frontend/tsconfig.json`, `frontend/vite.config.ts`

**Datos de demostración**: `backend/src/main/java/es/folio/data/DemoData.java`

**Docker y despliegue**: `.dockerignore`, `deploy/Dockerfile`, `deploy/backup.sh`, `deploy/docker-compose.yml`, `deploy/init-db.sh`

**Documentación**: `README.md`, `docs/AI.md`, `docs/API.md`, `docs/ARCHITECTURE.md`, `docs/DATABASE.md`, `docs/DECISIONS.md`, `docs/PROJECT_AUDIT.md`, `docs/ROADMAP.md`, `docs/TEST_PLAN.md`, `docs/TEST_REPORT.md`, `docs/USER_GUIDE.md`, `docs/database-intro.md`

**Gestión documental**: `backend/src/main/java/es/folio/documents/DocumentProcessor.java`, `backend/src/main/java/es/folio/documents/StorageConfig.java`

**Guiones y herramientas**: `backend/stop.sh`, `backend/wait.sh`, `run-tests.sh`, `tools/dbdoc.py`

**Inteligencia artificial**: `backend/src/main/java/es/folio/ai/AiService.java`, `backend/src/main/java/es/folio/ai/Anonymizer.java`, `backend/src/main/java/es/folio/ai/AnthropicProvider.java`, `backend/src/main/java/es/folio/ai/DraftService.java`, `backend/src/main/java/es/folio/ai/Embeddings.java`, `backend/src/main/java/es/folio/ai/LegalReader.java`, `backend/src/main/java/es/folio/ai/LocalAssistant.java`, `backend/src/main/java/es/folio/ai/OpenAiProvider.java`, `backend/src/main/java/es/folio/ai/Retriever.java`, `backend/src/main/java/es/folio/ai/ToolRegistry.java`

**Interfaz**: `frontend/src/Shell.tsx`, `frontend/src/lib/hooks.ts`, `frontend/src/lib/labels.ts`, `frontend/src/pages/Access.tsx`, `frontend/src/pages/Admin.tsx`, `frontend/src/pages/Agenda.tsx`, `frontend/src/pages/AssistantTools.tsx`, `frontend/src/pages/CaseDetail.tsx`, `frontend/src/pages/Clients.tsx`, `frontend/src/pages/Comms.tsx`, `frontend/src/pages/Deadlines.tsx`, `frontend/src/pages/Documents.tsx`, `frontend/src/pages/Invoices.tsx`, `frontend/src/pages/Money.tsx`, `frontend/src/pages/Portal.tsx`, `frontend/src/pages/Reports.tsx`, `frontend/src/pages/Settings.tsx`, `frontend/src/pages/audit.tsx`, `frontend/src/styles.css`, `frontend/src/ui/form.tsx`, `frontend/src/ui/index.tsx`

**Normativa y festivos**: 

**Pruebas**: `backend/src/test/java/es/folio/AccountsIT.java`, `backend/src/test/java/es/folio/AssistantIT.java`, `backend/src/test/java/es/folio/BillingIT.java`, `backend/src/test/java/es/folio/CaseFileIT.java`, `backend/src/test/java/es/folio/CrmAndCasesIT.java`, `backend/src/test/java/es/folio/DataIT.java`, `backend/src/test/java/es/folio/FakeModel.java`, `backend/src/test/java/es/folio/IntegrationTest.java`, `backend/src/test/java/es/folio/ProvidersIT.java`, `backend/src/test/java/es/folio/SecurityIT.java`, `backend/src/test/java/es/folio/unit/CryptoTest.java`, `frontend/e2e/modules.spec.ts`, `frontend/e2e/scenarios.spec.ts`, `frontend/e2e/screens.spec.ts`, `frontend/e2e/setup.ts`, `frontend/e2e/support.ts`, `frontend/test/setup.ts`

**SQL y migraciones**: 

**Seguridad y acceso**: `backend/src/main/java/es/folio/identity/AdminController.java`, `backend/src/main/java/es/folio/identity/AuthService.java`, `backend/src/main/java/es/folio/identity/OrgProvisioner.java`, `backend/src/main/java/es/folio/security/SecurityConfig.java`, `backend/src/main/java/es/folio/security/SessionFilter.java`

**Servidor, lo demás**: `backend/src/main/java/es/folio/FolioApplication.java`, `backend/src/main/java/es/folio/agenda/AgendaController.java`, `backend/src/main/java/es/folio/agenda/DeadlineService.java`, `backend/src/main/java/es/folio/agenda/NoticeController.java`, `backend/src/main/java/es/folio/agenda/TaskService.java`, `backend/src/main/java/es/folio/automation/AutomationController.java`, `backend/src/main/java/es/folio/automation/AutomationEngine.java`, `backend/src/main/java/es/folio/billing/BillingController.java`, `backend/src/main/java/es/folio/billing/BillingService.java`, `backend/src/main/java/es/folio/billing/CaseMoneyController.java`, `backend/src/main/java/es/folio/billing/EngagementService.java`, `backend/src/main/java/es/folio/billing/FiscalRecord.java`, `backend/src/main/java/es/folio/billing/Money.java`, `backend/src/main/java/es/folio/billing/TimeService.java`, `backend/src/main/java/es/folio/cases/CaseController.java`, `backend/src/main/java/es/folio/cases/CaseService.java`, `backend/src/main/java/es/folio/common/BaseEntity.java`, `backend/src/main/java/es/folio/common/Crypto.java`, `backend/src/main/java/es/folio/common/ErrorHandler.java`, `backend/src/main/java/es/folio/common/FolioProperties.java`, `backend/src/main/java/es/folio/common/Labels.java`, `backend/src/main/java/es/folio/common/Mailer.java`, `backend/src/main/java/es/folio/comms/CommsController.java`, `backend/src/main/java/es/folio/comms/CommsService.java`, `backend/src/main/java/es/folio/crm/ConflictService.java`, `backend/src/main/java/es/folio/crm/CrmController.java`, `backend/src/main/java/es/folio/data/DataController.java`, `backend/src/main/java/es/folio/data/ImportService.java`, `backend/src/main/java/es/folio/reports/ReportController.java`

## Nuevos

**Capturas**: `docs/capturas/acceso.png`, `docs/capturas/administracion.png`, `docs/capturas/calculo-plazo.png`, `docs/capturas/cliente.png`, `docs/capturas/expediente-tableta.png`, `docs/capturas/expediente.png`, `docs/capturas/panel-movil.png`, `docs/capturas/panel.png`, `docs/capturas/portal-movil.png`, `docs/capturas/segundo-factor.png`

**Carga y sus datos**: `loadtest/Evidence.java`, `loadtest/caidas.sh`, `loadtest/consistencia.sql`, `loadtest/docker-compose.carga.yml`, `loadtest/docker.sh`, `loadtest/estres.py`, `loadtest/export.py` y 48 archivos de resultados en `docs/performance`

**Configuración**: `.gitattributes`, `.github/workflows/ci.yml`, `frontend/.oxlintrc.json`

**Datos de demostración**: 

**Docker y despliegue**: `deploy/Caddyfile`, `deploy/docker-compose.demo.yml`, `deploy/docker-compose.tls.yml`, `deploy/restore.sh`

**Documentación**: `docs/BACKUP_RESTORE_REPORT.md`, `docs/DEMO.md`, `docs/DOCKER_REPORT.md`, `docs/E2E_FINAL_REPORT.md`, `docs/E2E_REPORT.md`, `docs/ENTREGA.md`, `docs/MCP.md`, `docs/PERFORMANCE_REPORT.md`, `docs/PRIVACY.md`, `docs/RELEASE_CHECKLIST.md`, `docs/SECURITY_REPORT.md`, `docs/STRESS_REPORT.md`, `docs/UI_REVIEW.md`, `docs/reports/CAMBIOS.md`, `docs/reports/FASES.md`, `docs/reports/ia-repeticion.json`, `docs/reports/ia.json`, `docs/reports/pruebas.json`

**Gestión documental**: 

**Guiones y herramientas**: `tools/evaluar_ia.py`, `tools/mcpdoc.py`, `tools/smoke.py`, `tools/testreport.py`

**Inteligencia artificial**: `backend/src/main/java/es/folio/ai/CaseFacts.java`, `backend/src/main/java/es/folio/ai/OpenAiClient.java`

**Interfaz**: `frontend/src/pages/Preview.tsx`, `frontend/src/pages/SettingsTabs.tsx`

**Normativa y festivos**: `docs/LEGAL_COMPLIANCE_REPORT.md`, `docs/legal/preceptos.json`, `tools/boe.py`, `tools/festivos.py`, `tools/legaldoc.py`

**Pruebas**: `backend/src/test/java/es/folio/AutomationsIT.java`, `backend/src/test/java/es/folio/ExternalServicesIT.java`, `backend/src/test/java/es/folio/IsolationIT.java`, `backend/src/test/java/es/folio/LegalIT.java`, `backend/src/test/java/es/folio/MatrixIT.java`, `backend/src/test/java/es/folio/RealServerIT.java`, `backend/src/test/java/es/folio/ai/HostileTextTest.java`, `backend/src/test/java/es/folio/security/SessionFilterTest.java`, `backend/src/test/java/es/folio/unit/LegalReaderTest.java`, `frontend/e2e/access.spec.ts`, `frontend/e2e/contract.mjs`, `frontend/e2e/drawers.spec.ts`, `frontend/e2e/journey.spec.ts`, `frontend/src/lib/api.test.ts`, `frontend/src/lib/format.test.ts`, `frontend/src/lib/hooks.test.tsx`, `frontend/src/pages/audit.test.tsx`, `frontend/src/pages/money.test.tsx`, `frontend/src/ui/form.test.tsx`, `frontend/test/render.tsx`

**SQL y migraciones**: `backend/src/main/resources/db/migration/V6__legal_texts.sql`

**Seguridad y acceso**: `backend/src/main/java/es/folio/security/BodyLimitFilter.java`

**Servidor, lo demás**: 
