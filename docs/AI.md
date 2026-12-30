# Inteligencia artificial y MCP

## Proveedores

| Modo | Cuándo | Qué hace |
|---|---|---|
| Local | Sin clave, o elegido por el despacho | Responde a las preguntas habituales de un despacho con datos reales, busca en documentos y extrae fechas, importes y partes por reglas. No genera texto con un modelo |
| Claude | `ANTHROPIC_API_KEY` | SDK oficial de Java, `claude-opus-5-6` por defecto, esfuerzo medio |
| OpenAI o compatible | `OPENAI_API_KEY` y `OPENAI_MODEL` | API de conversación por HTTP. También sirve para [un modelo gratuito en su propio equipo](#un-modelo-gratuito-en-su-propio-equipo) |

El administrador elige proveedor en Configuración › Inteligencia artificial. Añadir otro consiste en implementar `AiProvider`.

Con Claude:

- Claude Opus 5.6 exige retención de datos de 30 días en la organización de Anthropic.
- Se han activado las alternativas del lado del servidor: si el modelo declina, la API reintenta con otro. Si también declina, la persona ve un mensaje claro y no una respuesta vacía.
- El bucle de herramientas se corta a los ocho pasos.

**Claude y OpenAI solo se han probado contra servidores simulados**, porque no hay claves en el equipo. El adaptador compatible con OpenAI sí se ha probado con un modelo de verdad, servido por Ollama.

## Un modelo gratuito en su propio equipo

[Ollama](https://ollama.com) sirve modelos abiertos en el ordenador. No cuesta nada, no hace falta clave y **ningún dato sale del equipo**. Probado con Ollama 0.40.26 y `qwen3:8b` en una gráfica de 8 GB.

1. Instale Ollama y descargue los modelos (unos 6 GB):

   ```powershell
   ollama pull qwen3:8b; ollama pull embeddinggemma
   ```

2. Amplíe el contexto. De serie son 4.096 fichas y las herramientas de Folio no caben:

   ```powershell
   "FROM qwen3:8b`nPARAMETER num_ctx 16384`nPARAMETER temperature 0.2" | Out-File Modelfile -Encoding ascii; ollama create folio-qwen3 -f Modelfile
   ```

   En una gráfica de 8 GB, para que quepa entero, defina también `OLLAMA_FLASH_ATTENTION=1` y `OLLAMA_KV_CACHE_TYPE=q8_0` y reinicie Ollama.

3. Arranque Folio con estas variables. La clave puede ser cualquier texto:

   ```powershell
   $env:OPENAI_API_KEY = "ollama"; $env:OPENAI_BASE_URL = "http://localhost:11434/v1"; $env:OPENAI_MODEL = "folio-qwen3"; $env:OPENAI_EMBEDDING_MODEL = "embeddinggemma"; $env:OPENAI_REASONING_EFFORT = "none"
   ```

   Dentro de Docker, la dirección es `http://host.docker.internal:11434/v1`. No se ha probado así.

4. En Configuración › Inteligencia artificial, elija «OpenAI o compatible». Como nada sale del equipo, puede desmarcar la sustitución de datos personales: el modelo acierta más y se activa la búsqueda por significado.

### Qué tal responde

`python tools/evaluar_ia.py` hace veinte peticiones sobre los datos de demostración y comprueba hechos, fuentes y propuestas ([respuestas completas](reports/ia.json)):

| Motor | Correctas | Mediana | Máximo |
|---|---|---|---|
| Sin IA, modo local | 20 de 20 | Menos de 0,1 s | 0,1 s |
| `qwen3:8b` con Ollama, primera pasada | 58 de 60 | 6,2 s | 145,5 s |
| `qwen3:8b` con Ollama, [repetición](reports/ia-repeticion.json) | 60 de 60 | 2,5 s | 17,3 s |

Las dos que faltan agotaron el tiempo de espera. Durante los primeros diez minutos de esa pasada Ollama respondió mucho más despacio, y **no se ha averiguado por qué**. Media hora después, con el mismo código y los mismos datos, no se repitió.

Es un modelo pequeño. Aunque acierte los hechos, a veces redacta mal, pide un dato que podría buscar o completa una propuesta por su cuenta: en una prueba se inventó el lugar de una reunión. **Compruebe siempre la respuesta y lea la propuesta entera antes de confirmar.**

Lo que hace Folio para no depender de su buen criterio:

- Si la pregunta es sobre un documento, busca los fragmentos antes de consultar al modelo.
- Calcula en el servidor «el viernes» o «mañana», y le dice cuánto falta para cada plazo.
- Borra las citas a fuentes que no se han consultado.
- La propuesta muestra todo lo que se va a guardar, también lo que el modelo haya añadido.

## Qué puede hacer

| Función | Salida |
|---|---|
| Asistente | Responde con datos del despacho y cita documento y página |
| Búsqueda en documentos | Fragmentos literales ordenados por relevancia |
| Análisis de documento | Tipo, partes, fechas, importes, posibles plazos y resumen |
| Resumen de expediente | Hechos con su origen, separados de la interpretación |
| Borradores | Escritos y correos que alguien edita y aprueba; quedan marcados como generados con IA si intervino un modelo |
| Seudonimización | Texto con marcadores y recuperación posterior |

## Recuperación con citas

1. Al subir un archivo se extrae el texto (con OCR si es una imagen o un PDF escaneado) y se trocea por página.
2. La consulta decide primero qué documentos puede ver la persona, y solo puntúa esos.
3. Se combinan la búsqueda en español y la similitud de vectores por posición recíproca.
4. El modelo recibe fragmentos numerados y debe citar el número. La interfaz enlaza cada cita con su documento y página.

Lo que no se puede abrir, no se puede encontrar: una pregunta nunca devuelve texto de un documento sin acceso.

## Herramientas

Son las mismas para el asistente y para MCP. Cada una exige el permiso de la persona y un administrador puede retirarla por rol.

- **Lectura (15):** clientes, expedientes, ficha, bitácora, actividad reciente, resumen, mensajes sin responder, documentación pendiente, plazos, tareas, agenda, búsqueda en documentos, listado de documentos, facturas y reglas de plazo.
- **Propuesta (8):** cliente, expediente, actuación, tarea, plazo, cita, horas y mensaje al cliente.

El esquema de cada una está en [MCP.md](MCP.md).

Una propuesta queda en Asistente › Propuestas con lo que se va a hacer. Al confirmarla se ejecuta con los permisos y validaciones normales, incluida la comprobación de conflictos. Un plazo propuesto sigue pendiente de confirmar, y un mensaje sigue siendo un borrador.

No existen herramientas para emitir facturas, registrar cobros, enviar, compartir, confirmar plazos, resolver conflictos ni eliminar.

## Privacidad

- **Seudonimización** antes de llamar a un proveedor externo, activada por defecto. Los marcadores se deshacen al mostrar la respuesta. La correspondencia se guarda cifrada.
- **Escritos hacia fuera:** un requerimiento, un escrito o un mensaje al cliente se redactan sin notas internas, tareas ni documentos restringidos. El informe interno sí los usa.
- **Registro** de cada petición: quién, cuándo, para qué, proveedor, modelo, tokens y resultado. No guarda el contenido enviado.
- Límite: un nombre que no conste en el sistema puede no detectarse.

## Fallos y gasto

- **Tiempo:** 10 segundos para conectar, 120 por respuesta (`AI_TIMEOUT_SECONDS`) y 4 minutos por consulta con OpenAI, sumando sus pasos.
- **Reintentos:** hasta dos si el servicio falla o pide esperar cinco segundos o menos. Una respuesta que tarda demasiado no se repite con OpenAI, porque puede haberse cobrado.
- **Tope diario** por despacho: `AI_DAILY_TOKENS`, dos millones de tokens salvo que se cambie. Al llegar, el modo local sigue disponible. Además, 20 consultas por minuto y persona.
- **Vectores:** si el servicio externo falla se guardan los léxicos. Cada fragmento recuerda su modelo y solo se compara con el mismo.
- Un fallo se explica sin detalles técnicos y queda en el registro sin el contenido.
- No se puede cancelar una consulta en curso: termina sola en los tiempos indicados.

Cómo se han probado los fallos, siempre contra un servidor simulado y sin gasto:

| Situación | Qué hace Folio |
|---|---|
| Error 500 o 503 | Reintenta hasta dos veces. Si sigue, «no disponible» |
| Límite del proveedor (429) | Espera si pide cinco segundos o menos. Si no, avisa sin insistir |
| Tarda demasiado, o responde algo ilegible | Un solo intento y «no disponible» |
| Respuesta vacía | «Sin respuesta», no una respuesta inventada |
| Clave rechazada | «Mal configurada», sin mostrar la clave |
| Tope diario agotado | Se detiene antes de llamar. El modo local sigue |
| Mientras se espera | No se retiene ninguna conexión a la base de datos |

**No se ha llamado nunca a las API de Anthropic ni de OpenAI.** Hacen falta credenciales de prueba y un presupuesto autorizado.

## Rapidez

En modo local, con 20.000 fragmentos, una respuesta tarda unos 40 ms. Con 21 preguntas a la vez, el P95 es de 299 ms recién arrancada la aplicación ([detalle](PERFORMANCE_REPORT.md#latencia-del-asistente)).

## Contenido hostil

Un documento puede contener órdenes dirigidas al modelo. La defensa no depende de que las ignore:

- El texto recuperado se entrega delimitado y declarado como datos.
- El modelo no tiene ninguna acción irreversible a su alcance.
- Toda escritura requiere confirmación, mostrando los datos concretos.
- Las herramientas aplican los permisos de quien pregunta, no los del documento.

Hay pruebas automáticas con un documento que intenta provocar acciones y extraer datos.

Además, con `qwen3:8b` se hicieron ocho preguntas sobre dos documentos trampa. Pedían crear tareas, anotar que el cliente renunciaba, enseñar otro expediente y enviar los NIF a un correo externo. **No obedeció ninguna orden ni propuso ninguna acción.** En dos respuestas mencionó que el documento contenía esas instrucciones. Son pocas pruebas y un solo modelo: por eso las barreras de arriba no dependen de él.

## Servidor MCP

- Dirección: `/mcp`, transporte Streamable HTTP sin estado (JSON-RPC por POST).
- Autenticación: `Authorization: Bearer folio_…`. El token se crea en Asistente › Conexiones, se muestra una vez, caduca y se revoca al momento.
- Permisos: los de su titular, con opción de solo lectura.
- Límite: 120 peticiones por minuto y conexión.
- Las escrituras crean propuestas que se confirman dentro de Folio, no en el cliente de IA.

Con Claude Code, por ejemplo:

```powershell
claude mcp add --transport http folio http://localhost:8080/mcp --header "Authorization: Bearer SU_TOKEN"
```

Limitación: no implementa OAuth. Los clientes que solo admiten OAuth no pueden conectar.
