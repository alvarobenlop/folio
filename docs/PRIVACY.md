# Guía de protección de datos

Qué ofrece Folio para cumplir obligaciones de protección de datos, y qué debe hacer el despacho. **Es una guía de uso, no asesoramiento jurídico ni una declaración de conformidad** con el RGPD, la LOPDGDD ni el ENS. Revísela con quien lleve la protección de datos antes de tratar datos reales.

## Quién es quién

Cada despacho decide para qué usa los datos de sus clientes: es el responsable del tratamiento. Quien aloja Folio, y cualquier proveedor que reciba datos, actúa por su encargo y necesita un contrato.

| Proveedor | Qué recibe | Cuándo |
|---|---|---|
| Alojamiento y copias | Todo | Siempre, salvo que se instale en el propio despacho |
| Anthropic, OpenAI o similar | Preguntas y fragmentos de documentos | Solo si se activa. Seudonimizados, si se deja marcado |
| Modelo en el propio servidor ([Ollama](AI.md#un-modelo-gratuito-en-su-propio-equipo)) | Nada sale del equipo | Si se activa |
| Correo saliente y WhatsApp | El mensaje y sus destinatarios | Al enviar |

## Derechos de las personas

| Derecho | Cómo atenderlo en Folio |
|---|---|
| Acceso y portabilidad | Ficha del cliente › Más acciones › **Exportar todos sus datos**: un ZIP con tablas y documentos |
| Rectificación | Editar la ficha. El cambio queda en la auditoría |
| Supresión | Enviar a la papelera y borrar definitivamente desde Administración, con permiso y confirmación escrita |
| Limitación u oposición | Archivar al cliente, desmarcar los envíos comerciales y retirar su acceso al portal |

**Folio impide borrar lo que puede ser obligatorio conservar:** clientes con expedientes, facturas o presupuestos, y expedientes cerrados hace menos años de los que fije el despacho en Configuración (seis de serie). Ese plazo lo decide el despacho: seis no es una recomendación legal.

Lo que hay que saber antes de responder:

- La exportación incluye notas internas. Revísela antes de entregarla: puede haber datos de otras personas o secreto profesional.
- El borrado no alcanza a las copias de seguridad hasta que caducan (30 días de serie en `deploy/backup.sh`), ni a los mensajes ya enviados.
- La auditoría no se puede borrar desde la aplicación. Guarda qué se hizo y sobre qué ficha.

## Si hay un incidente

El artículo 33 del RGPD da **72 horas desde que se conoce** para notificar a la autoridad de control, salvo que sea improbable que suponga un riesgo para las personas.

1. **Contener.** Administración › Usuarios: desactivar la cuenta afectada, lo que cierra sus sesiones. Asistente › Conexiones MCP: revocar. En el servidor, cortar el acceso si hace falta.
2. **Conservar pruebas.** Copie la base y los registros antes de tocar nada. No restaure encima.
3. **Averiguar el alcance.** Administración › Accesos muestra quién entró, cuándo y desde dónde. Administración › Auditoría, qué vio, descargó, exportó o cambió.
4. **Cambiar secretos.** Contraseñas de la base, claves de S3, correo e IA. Si se ha filtrado `APP_SECRET_KEY`, hay que volver a cifrar: hoy no hay una herramienta para ello.
5. **Decidir y documentar.** Aunque no se notifique, el responsable debe dejar constancia del incidente y de por qué no.
6. **Avisar a las personas afectadas** si el riesgo para ellas es alto (artículo 34).

## Antes de usar datos reales

- [ ] Registro de actividades de tratamiento con Folio incluido.
- [ ] Decidir si hace falta una evaluación de impacto. Un despacho puede tratar datos de salud o condenas penales.
- [ ] Contratos con cada proveedor de la primera tabla, y ubicación de los datos.
- [ ] Plazo de conservación del despacho, puesto en Configuración.
- [ ] Texto informativo para los clientes. La ficha guarda la fecha en que se les informó.
- [ ] Segundo factor activado para todo el personal.
- [ ] Decisión escrita sobre el uso de IA externa y su seudonimización, que [no es infalible](AI.md#privacidad).
- [ ] Copias cifradas, con la clave guardada aparte, y una restauración ensayada.

## Medidas técnicas

Aislamiento entre despachos, permisos, cifrado de documentos, registro de accesos y copias: [SECURITY_REPORT](SECURITY_REPORT.md) y [ARCHITECTURE](ARCHITECTURE.md). Los datos de las fichas **no** van cifrados dentro de la base: cifre el disco del servidor.
