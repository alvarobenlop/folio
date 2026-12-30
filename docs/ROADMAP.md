# Hoja de ruta

## Hecho

| Fase | Contenido |
|---|---|
| 1. Base | Auditoría, arquitectura, esquema, aislamiento, acceso, papeles |
| 2. Núcleo | Clientes, conflictos, expedientes, documentos, plazos, agenda, tareas |
| 3. Economía | Presupuestos, encargos, facturas, cobros, provisiones, igualas, conciliación |
| 4. Relación | Comunicaciones, portal, automatizaciones, notificaciones judiciales importadas |
| 5. IA | Asistente, recuperación con citas, análisis, borradores, seudonimización, MCP |
| 6. Gestión | Informes, importación y exportación, papelera, auditoría |
| 7. Calidad | Pruebas, seguridad, carga, documentación |

## Antes de usarlo con clientes reales

1. Desplegar en un servidor con su dominio. En Docker Desktop ya funciona, con HTTPS ([informe](DOCKER_REPORT.md)).
2. Probar Claude u OpenAI (con un modelo propio ya funciona), el proveedor de correo y WhatsApp con credenciales reales y un presupuesto autorizado.
3. Prueba de intrusión externa y revisión jurídica de las reglas de plazo por un procesalista.
4. Evaluación de impacto de protección de datos, contratos de encargado y ubicación de los datos.
5. Programar las copias en el servidor y ensayar allí la restauración.

## Siguiente

| Tarea | Motivo |
|---|---|
| Firma electrónica con proveedor cualificado | Hoy es simulada |
| Adaptar la facturación a VeriFactu | Obligatorio antes de vender Folio como programa de facturación en España ([detalle](LEGAL_COMPLIANCE_REPORT.md)) |
| Factura electrónica entre empresas | Obligación en despliegue: confirmar fechas |
| Sincronizar Gmail u Outlook y calendarios | Hoy: correo saliente y descarga `.ics` |
| OAuth en el servidor MCP | Clientes de IA que no aceptan token |
| Bandeja de salida transaccional | Que ningún evento se pierda si cae el proceso |
| Rotación de la clave de cifrado | Hoy cambiarla exige volver a cifrar a mano |
| Conexión directa con LexNET | Hoy se importan los archivos descargados |
| Redis y bloqueo del planificador | Varias réplicas |
| `pgvector` | Decenas de miles de documentos por despacho |
| Festivos de 2028 y Valle de Arán | Publicación anual en el BOE |
