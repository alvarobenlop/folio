# Guion de la demostración

Unos 20 minutos. Prepare datos limpios con `backend/dev.sh --reset` y entre como `diego@almenara.example`. La misma secuencia se ejecuta sola con:

```powershell
npx --prefix frontend playwright test --config frontend/playwright.config.ts -g "Recorrido completo"
```

## Recorrido

| Paso | Dónde | Qué enseñar |
|---|---|---|
| 1. Entrar | Acceso | Segundo factor disponible en Configuración › Mi cuenta |
| 2. Panel | Inicio | Plazos cercanos, tareas y actividad según el papel |
| 3. Crear cliente | Crear › Cliente | Valida el NIF y busca duplicados |
| 4. Conflictos | Misma ventana | Escriba «Construcciones Valdemar» como parte contraria: es cliente y exige decidir |
| 5. Abrir expediente | Ficha del cliente | Número correlativo asignado al guardar |
| 6. Partes | Expediente › Partes | Contrario, procurador, juzgado |
| 7. Subir documento | Añadir › Documento | El tipo se comprueba por el contenido |
| 8. Analizar | Documento › Análisis | Partes, fechas e importes con su página |
| 9. Resumen | Expediente › IA | Hechos separados de la interpretación |
| 10. Actuación | Añadir › Actuación | Nota interna o visible para el cliente |
| 11. Plazo | Añadir › Plazo | Texto literal del artículo, días excluidos y confirmación humana |
| 12. Calendario | Agenda | El plazo confirmado ya aparece |
| 13. Tarea | Añadir › Tarea | Responsable y aviso |
| 14. Presupuesto | Economía | Aceptado, genera la hoja de encargo |
| 15. Horas y gastos | Añadir › Horas, Gasto | Un suplido no lleva IVA |
| 16. Factura | Economía › Preparar factura | Una vez emitida no se puede modificar |
| 17. Acceso del cliente | Ficha › Más acciones | Enlace de activación en modo demostración |
| 18. Portal | Otra ventana del navegador | Solo lo compartido, sin notas internas |
| 19. Asistente | Asistente | Responde citando el documento y propone sin ejecutar |
| 20. Auditoría | Expediente › Auditoría | Quién hizo qué y cuándo |

La prueba automática más larga recorre 27 pasos y añade el segundo factor, la notificación judicial y el cobro: [E2E_FINAL_REPORT](E2E_FINAL_REPORT.md).

## Explicación técnica

| Tema | Idea principal | Detalle |
|---|---|---|
| Arquitectura | Un monolito modular: Spring Boot sirve la API y la interfaz React | [ARCHITECTURE](ARCHITECTURE.md) |
| Datos | PostgreSQL con claves compuestas por despacho | [DATABASE](DATABASE.md) |
| Aislamiento | Cuatro barreras. Aunque falle una consulta, la base no entrega filas de otro despacho | [ARCHITECTURE](ARCHITECTURE.md#aislamiento-entre-despachos) |
| Seguridad | Permisos en el servidor, cifrado de documentos y auditoría inalterable | [SECURITY_REPORT](SECURITY_REPORT.md) |
| IA | Cualquier escritura es una propuesta que confirma una persona | [AI](AI.md) |
| Búsqueda en documentos | Texto completo en español combinado con vectores, filtrado antes por permisos | [AI](AI.md#recuperación-con-citas) |
| Seudonimización | Antes de enviar nada a un proveedor externo. No es infalible | [AI](AI.md#privacidad) |
| Automatizaciones | Se lanzan al confirmarse la operación, con clave única para no repetirse | [ARCHITECTURE](ARCHITECTURE.md#procesos-en-segundo-plano) |
| Rendimiento | Medido con carga real en un equipo | [PERFORMANCE_REPORT](PERFORMANCE_REPORT.md) |
| Pruebas | Contra PostgreSQL y servidor web reales, y en navegador | [TEST_REPORT](TEST_REPORT.md) |
| Limitaciones | IA externa y WhatsApp sin probar con credenciales, sin VeriFactu y sin intrusión externa | [RELEASE_CHECKLIST](RELEASE_CHECKLIST.md) |
| Evolución | Lo siguiente y por qué | [ROADMAP](ROADMAP.md) |

## Preguntas probables

- **¿Qué pasa si la IA se equivoca?** No cambia nada sin confirmación. Las citas llevan al documento original.
- **¿Funciona sin IA externa?** Sí, en modo local, con menos capacidad y avisándolo.
- **¿Cumple VeriFactu?** No. Falta el envío, el QR y la declaración responsable ([detalle](LEGAL_COMPLIANCE_REPORT.md#verifactu)).
- **¿Se puede vender ya?** No. Antes van las tareas de [producción](RELEASE_CHECKLIST.md#antes-de-producción).
