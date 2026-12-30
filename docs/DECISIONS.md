# Decisiones

Cada una dice qué se eligió, por qué y qué se pierde.

1. **Monolito modular.** Un despacho necesita transacciones que cruzan módulos (cobrar horas, emitir la factura, auditar). Separar servicios añadiría fallos parciales sin beneficio a esta escala. Los paquetes permiten extraer uno si hiciera falta.

2. **React en lugar de Angular.** Ambas opciones valían. React con TanStack Query resuelve caché, carga y reintentos con poco código. No se usa biblioteca de componentes: el sistema visual es propio y pequeño.

3. **Aislamiento en la base de datos.** Un filtro olvidado en el código sería una filtración entre despachos. Con RLS y un rol sin privilegios, devuelve cero filas. Cuesta escribir las políticas con cuidado para que usen los índices (decisión 16).

4. **PostgreSQL embebido para desarrollo y pruebas.** Se eligió cuando no había Docker en el equipo, y evita depender de él. Las pruebas usan el mismo motor que producción, no una base en memoria con otro comportamiento.

5. **Vectores sin `pgvector`.** La extensión no está en la distribución embebida. Los vectores se guardan como `real[]` y la similitud se calcula de forma exacta sobre los fragmentos que la persona puede ver, combinada con la búsqueda en español. Es correcto y suficiente para miles de documentos por despacho; con cientos de miles convendrá `pgvector`.

6. **Vector local léxico.** Sin proveedor externo se usa un vector de palabras y trigramas, y la interfaz lo llama «léxico, no semántico». Los vectores de OpenAI solo se piden si el despacho eligió ese proveedor y desactivó la seudonimización, porque el texto saldría sin proteger.

7. **Modo local sin modelo.** Sin clave, el asistente consulta datos, busca y extrae por reglas. Se rotula así: no se finge que haya un modelo.

8. **La IA propone, la persona confirma.** Las herramientas de escritura crean una propuesta que caduca. Emitir facturas, registrar cobros, enviar mensajes, compartir documentos, confirmar plazos y resolver conflictos no existen como herramientas.

9. **Plazos: motor de reglas con traza.** Cada regla cita el precepto y su dirección del BOE. El resultado guarda los días excluidos y su motivo. No entra en vigor hasta que lo confirma quien tenga permiso. Los festivos cargados son los publicados en el BOE para 2026 y 2027 (nacionales y autonómicos); los locales los añade cada despacho, y si faltan se avisa. No está cargada la sustitución propia del Valle de Arán.

10. **OCR como proceso externo.** El enlace nativo de Tesseract con Java está bloqueado por la directiva de aplicaciones del equipo, que no se ha modificado. La aplicación llama a una orden que imprime el TSV de Tesseract: el binario oficial en servidores, y una versión WebAssembly en desarrollo.

11. **Facturas inmutables.** Un disparador de la base impide cambiar o borrar una factura emitida; se corrige con una rectificativa. Se genera el registro encadenado con la huella descrita por la AEAT, comprobada con su ejemplo oficial. **No se envía a la AEAT ni se declara cumplir VeriFactu**: falta el envío, el QR verificable en producción y la declaración responsable del productor. Las fechas de obligatoriedad han cambiado varias veces; compruébelas antes de planificar. Los plazos vigentes, incluido el de quien produce y vende el programa, están en [LEGAL_COMPLIANCE_REPORT.md](LEGAL_COMPLIANCE_REPORT.md).

12. **IRPF sobre honorarios y gastos, no sobre suplidos.** Los suplidos pagados en nombre del cliente quedan fuera de la base de IVA y de la retención.

13. **Firma simulada.** Un proveedor cualificado exige contrato. El adaptador define el contrato que debe cumplir y la implementación actual se muestra como simulada en el documento, la evidencia y el portal.

14. **Límite de peticiones en memoria y una sola réplica.** Evita Redis mientras no se necesite. Con varias réplicas hay que mover ahí el límite y añadir un bloqueo al planificador.

15. **MCP con token personal.** Token de un solo uso visual, guardado como hash, revocable, con caducidad y con los permisos de su titular. No implementa OAuth, así que los clientes que lo exijan no podrán conectar.

16. **RLS escrita para usar índices.** La primera política, `org_id = X or sistema`, obligaba a leer la tabla entera. Se cambió por `org_id = any(despachos visibles)`, equivalente e indexable (migración V5). Además, con RLS PostgreSQL solo usa estadísticas e índices con operadores que considera seguros: comparar `timestamptz` con `date` no lo es, y la agenda estimaba 1 fila en vez de 500. Se compara con el tipo exacto. Medido en el [informe](PERFORMANCE_REPORT.md#efecto-de-la-migración-v5).

17. **WhatsApp solo por la API oficial.** Con la ventana de 24 horas: fuera de ella no se envía texto libre. No se automatiza WhatsApp Web.

18. **La papelera respeta la conservación.** Lo eliminado se recupera desde la papelera. El borrado definitivo exige permiso propio y se rechaza en lo que deba conservarse durante el plazo que fija el despacho.

19. **La seudonimización no es infalible.** Sustituye los nombres registrados en el expediente, identificadores, teléfonos, correos, cuentas y direcciones. Un nombre suelto que no conste en el sistema puede pasar. La interfaz enseña el resultado para revisarlo.
20. **Una comprobación de conflictos caduca sola.** Al dar de alta se repite la búsqueda con el papel real de cada persona. Si aparece algo que nadie revisó, la autorización anterior no sirve.
21. **Cerrar un expediente avisa, no impide.** Con facturas, plazos, tareas u horas pendientes hay que confirmarlo y queda escrito en la bitácora. Nada se borra.
22. **Los fallos del segundo factor bloquean igual que los de la contraseña.** Solo completar la entrada pone el contador a cero.
23. **Tope de 2 MB antes de identificar a quien llama.** Solo las subidas de archivos con testigo CSRF pueden ser mayores.
24. **Bloqueos que no chocan con las claves foráneas.** Donde hay que reservar una fila se usa `for no key update`: impide que otra operación la modifique, pero permite anotar referencias a ella. Con `for update`, entrar y emitir una factura a la vez podían esperarse mutuamente.
25. **Los textos ajenos se leen con tope.** Toda expresión regular que recorre un documento tiene longitudes acotadas, y se comprueba con textos preparados para atascarla.
26. **Un servicio caído responde 503, no 500.** Base de datos, correo, antivirus y almacén de documentos tienen su propio mensaje. Lo que dependía de ellos no se guarda a medias.
27. **RustFS en lugar de MinIO.** MinIO retiró sus imágenes públicas de Docker. La aplicación usa el protocolo S3 y cifra antes de enviar, así que el almacén se puede cambiar sin tocar el código.
28. **Las consultas repetidas llevan solo los filtros que usan.** Con condiciones del tipo «sin filtro o igual a», PostgreSQL puede preparar un plan reutilizable muy lento. Apareció en la búsqueda del asistente y lo vigila `AssistantIT`.
29. **Ningún papel de la aplicación es superusuario, tampoco en Docker.** El propietario solo migra. El superusuario se queda sin contraseña y solo se usa desde dentro del contenedor, para las copias.
30. **HTTPS con Caddy, en una capa aparte.** Pide y renueva los certificados sin tareas añadidas. Quien ya tenga un proxy no la necesita.
31. **De las cabeceras de proxy, solo `X-Forwarded-For` y `X-Forwarded-Proto`.** El modo `framework` de Spring atiende también a `Forwarded`, que muchos proxys dejan pasar tal como la envía el cliente.
32. **Sin compilación JIT en PostgreSQL.** Las consultas de Folio duran milisegundos y compilarlas cuesta más que ejecutarlas.
33. **Los fragmentos se buscan antes de preguntar al modelo.** Un modelo pequeño a veces no llama a la herramienta y contesta de memoria. Si la pregunta es sobre un documento, Folio ya se los da.
34. **Las fechas las calcula el servidor.** Un modelo se equivoca con «el viernes». La herramienta acepta la expresión y la convierte al proponer, no al confirmar.
35. **Una IA en el propio equipo usa el adaptador de OpenAI.** Ollama ofrece la misma interfaz: no hace falta otro proveedor que mantener.
