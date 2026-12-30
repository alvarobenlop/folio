# Herramientas MCP

Generado con `python tools/mcpdoc.py` a partir de lo que devuelve el servidor en `tools/list`. Cómo conectarse y qué seguridad tiene: [AI.md](AI.md#servidor-mcp).

- **Dirección:** `POST /mcp`, JSON-RPC 2.0, con `Authorization: Bearer <token>`.
- **Token:** lo crea cada persona en Asistente › Conexiones MCP. Hereda sus permisos, caduca, y se puede renovar o revocar.
- **Escritura:** nunca es directa. Deja una propuesta que la persona confirma en Folio. Una conexión de solo lectura no ve esas herramientas.
- **Un argumento que no esté en su tabla se rechaza**, igual que un valor fuera de la lista.

La lista de cada persona depende de su papel: aquí figura la de un administrador.

## Consulta (15)

### `buscar_clientes`

Busca clientes por nombre, NIF, correo o teléfono.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `texto` | string | No | Nombre, NIF, correo o teléfono; sin él, todos |

### `buscar_expedientes`

Busca expedientes por referencia, asunto, cliente o número de autos.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `texto` | string | No | Referencia, asunto, cliente o autos |
| `situacion` | string | No | Filtra por situación. ABIERTO: los que siguen pendientes. Valores: `PREVIO`, `ABIERTO`, `CERRADO` |
| `solo_mios` | boolean | No | Solo los que lleva o en los que participa quien pregunta |

### `consultar_expediente`

Ficha del expediente: estado, órgano, autos, partes y equipo.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente, con el formato AAAA/NNN |

### `consultar_bitacora`

Actuaciones registradas en un expediente, de la más reciente a la más antigua.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente |

### `consultar_actividad`

Qué ha ocurrido: actuaciones de un expediente, o de todos los que la persona puede ver, entre dos fechas. De la más reciente a la más antigua.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | No | Referencia del expediente; sin ella, todos |
| `desde` | string | No | Fecha AAAA-MM-DD |
| `hasta` | string | No | Fecha AAAA-MM-DD |

### `resumir_expediente`

Todo lo que consta en un expediente, frase a frase y con su origen: ficha, partes, plazos, actuaciones, tareas pendientes, documentos e importes. No valora.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente |

### `mensajes_sin_responder`

Conversaciones en las que el cliente espera respuesta del despacho.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | No | Referencia del expediente |

### `documentacion_pendiente`

Lo que consta como pendiente de aportar, firmar o justificar: tareas sobre documentación, hojas de encargo sin firmar, gastos sin justificante y documentos que no se han podido leer. Folio no sabe qué documentos exige cada asunto.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | No | Referencia del expediente; sin ella, todos |

### `consultar_plazos`

Plazos procesales abiertos, con su vencimiento y si están confirmados.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | No | Referencia del expediente |
| `desde` | string | No | Fecha AAAA-MM-DD |
| `hasta` | string | No | Fecha AAAA-MM-DD |

### `consultar_tareas`

Tareas abiertas.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | No | Referencia del expediente |
| `solo_mias` | boolean | No | Solo las asignadas a quien pregunta |

### `consultar_agenda`

Citas, plazos y tareas entre dos fechas.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `desde` | string | No | Fecha AAAA-MM-DD; por defecto hoy |
| `hasta` | string | No | Fecha AAAA-MM-DD; por defecto siete días después |

### `buscar_en_documentos`

Busca en el contenido de los documentos y devuelve fragmentos literales con documento y página. Úsala antes de afirmar qué dice un documento.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `consulta` | string | Sí | Qué se busca |
| `expediente` | string | No | Referencia del expediente para acotar la búsqueda |

### `listar_documentos`

Documentos de un expediente.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente |
| `texto` | string | No | Filtro por nombre o contenido |

### `consultar_facturas`

Facturas y su situación de cobro.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | No | Referencia del expediente |
| `estado` | string | No | Situación. Valores: `BORRADOR`, `EMITIDA`, `PARCIAL`, `PAGADA`, `VENCIDA`, `RECTIFICADA` |
| `texto` | string | No | Número o cliente |

### `listar_reglas_plazo`

Reglas procesales configuradas, con su código y base legal.

Sin argumentos.

## Propuesta (8)

### `crear_cliente`

Propone dar de alta un cliente. Al confirmar se comprueban los conflictos de intereses. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `tipo` | string | Sí | Tipo de cliente. Valores: `PERSONA_FISICA`, `PERSONA_JURIDICA`, `AUTONOMO` |
| `nombre` | string | Sí | Nombre de pila o razón social |
| `apellidos` | string | No | Apellidos |
| `nif` | string | No | NIF, NIE o CIF |
| `correo` | string | No | Correo |
| `telefono` | string | No | Teléfono |
| `notas` | string | No | Notas |

### `crear_expediente`

Propone abrir un expediente a un cliente existente. Al confirmar se comprueban los conflictos de intereses. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `cliente` | string | Sí | Nombre completo, NIF o id del cliente |
| `asunto` | string | Sí | Título del asunto |
| `area` | string | Sí | Área: Civil, Penal, Laboral, Familia, Mercantil… |
| `procedimiento` | string | No | Tipo de procedimiento |
| `descripcion` | string | No | Descripción |

### `registrar_actuacion`

Propone anotar una actuación en la bitácora de un expediente. Queda como nota interna. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente |
| `titulo` | string | Sí | Título de la actuación |
| `descripcion` | string | No | Detalle |
| `tipo` | string | No | Tipo de actuación. Valores: `LLAMADA`, `REUNION`, `CORREO`, `NOTIFICACION`, `PRESENTACION`, `RESOLUCION`, `ESCRITO`, `CONSULTA`, `GESTION`, `INTERNA` |
| `fecha` | string | No | Fecha AAAA-MM-DD |

### `crear_tarea`

Propone crear una tarea. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `titulo` | string | Sí | Qué hay que hacer |
| `descripcion` | string | No | Detalle |
| `expediente` | string | No | Referencia del expediente |
| `asignar_a` | string | No | Nombre de la persona del despacho; por defecto quien pregunta |
| `prioridad` | string | No | Prioridad. Valores: `BAJA`, `MEDIA`, `ALTA`, `URGENTE` |
| `vence` | string | No | Si la persona dice un día («el viernes», «mañana»), copie esa expresión sin convertirla. Si da una fecha, AAAA-MM-DD |

### `proponer_plazo`

Propone un plazo procesal. Con código de regla, la calculadora del despacho obtiene el vencimiento. Siempre queda sin confirmar hasta que lo valide un profesional. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente |
| `titulo` | string | Sí | Nombre del plazo |
| `regla` | string | No | Código de regla obtenido con listar_reglas_plazo |
| `notificado` | string | No | Fecha de notificación AAAA-MM-DD; obligatoria con regla |
| `vence` | string | No | Vencimiento AAAA-MM-DD si no se usa regla |
| `notas` | string | No | Notas |

### `crear_cita`

Propone una cita en la agenda. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `titulo` | string | Sí | Título |
| `inicio` | string | Sí | Si la persona dice un día, copie la expresión con la hora («viernes 10:00»). Si da una fecha, AAAA-MM-DDTHH:MM |
| `minutos` | integer | No | Duración en minutos |
| `tipo` | string | No | Tipo. Valores: `SENALAMIENTO`, `VISTA`, `REUNION`, `LLAMADA`, `PRESENTACION`, `OTRO` |
| `lugar` | string | No | Lugar |
| `expediente` | string | No | Referencia del expediente |

### `registrar_horas`

Propone registrar tiempo trabajado en un expediente. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente |
| `minutos` | integer | Sí | Minutos |
| `actividad` | string | Sí | Actividad |
| `descripcion` | string | No | Detalle |
| `fecha` | string | No | Fecha AAAA-MM-DD; por defecto hoy |

### `preparar_mensaje`

Prepara un borrador de mensaje para el cliente. Nunca se envía: una persona lo revisa y lo envía desde Comunicaciones. Requiere que la persona lo confirme en Folio.

| Argumento | Tipo | Obligatorio | Descripción |
|---|---|---|---|
| `expediente` | string | Sí | Referencia del expediente |
| `asunto` | string | Sí | Asunto |
| `texto` | string | Sí | Texto del mensaje |
