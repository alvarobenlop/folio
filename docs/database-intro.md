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
