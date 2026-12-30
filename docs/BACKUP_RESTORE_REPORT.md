# Informe de copias y restauración

Probado el 29 de diciembre de 2026, siempre sobre copias o entornos desechables. La base original no se ha modificado.

## Qué hay que copiar

| Pieza | Dónde está | Si falta |
|---|---|---|
| Base de datos | PostgreSQL | Se pierde todo menos los archivos |
| Documentos | `STORAGE_PATH` o el depósito S3, cifrados | Quedan las fichas sin su contenido |
| `APP_SECRET_KEY` | Gestor de secretos, **aparte de las copias** | Ni los documentos ni los secretos cifrados se pueden recuperar |

## Qué se ha probado

| Prueba | Resultado |
|---|---|
| Copia de la base de desarrollo antes de empezar, y arranque de esa copia | 73 tablas y 1.836 filas idénticas. 31 documentos con la misma huella SHA-256 |
| Copia en caliente de un PostgreSQL 17.12 externo, con la aplicación en marcha | 1,9 s para 72 MB |
| Restaurarla en otro servidor | Arranca en 3,4 s. 73 tablas, 1.583 filas, ninguna diferencia |
| Dañar el original: borrar un expediente y todos los documentos | El original deja de mostrar el expediente |
| La aplicación sobre la restauración | El expediente sigue ahí y su documento se descarga idéntico. Después, las 14 comprobaciones de [smoke.py](../tools/smoke.py) se superan |
| Migraciones sobre la restauración | Ninguna pendiente: reconoce la versión 6 |

Estas copias son físicas: los archivos de PostgreSQL, con `pg_backup_start` y `pg_backup_stop`. Las de los guiones, en Docker, son lógicas y están justo debajo.

## Los guiones de `deploy`

[backup.sh](../deploy/backup.sh) hace una copia lógica cifrada con `pg_dump` y [restore.sh](../deploy/restore.sh) la recupera.

| Parte | Estado |
|---|---|
| Cifrado AES-256, huellas, permisos y borrado de copias antiguas | Ejecutado |
| Rechazar una copia alterada antes de tocar nada | Ejecutado |
| Negarse a sustituir datos sin confirmación expresa | Ejecutado |
| Copia en modo `compose`, con la aplicación en marcha | 1,2 s. 0,25 MB de base y 9,5 MB de documentos |
| Restauración en modo `compose`, en un proyecto nuevo y vacío | 7,9 s. Las 73 tablas (2.911 filas) coinciden, con sus 81 políticas de aislamiento, su propietario y sus permisos |
| La aplicación sobre lo restaurado | El expediente y su documento siguen, idénticos. 14 de 14 comprobaciones. Ninguna migración pendiente |
| Copia con 70 personas trabajando, y su restauración | 11,6 s y 31 s para 243 MB. Consistencia correcta y los 400 últimos documentos, enteros ([detalle](STRESS_REPORT.md#resistencia)) |
| Modo sin `compose`, con `pg_dump` instalado en el servidor | **Sin ejecutar** con las herramientas reales: en el ensayo se sustituyeron por programas de prueba |

La base de la prueba era pequeña: con más datos tardará más. Ensaye una restauración completa en su servidor antes de confiar en ellos.

## Cómo recuperar

1. Prepare un destino aparte. No restaure encima del original hasta haberlo comprobado.
2. Tenga a mano la frase de la copia y la `APP_SECRET_KEY` de cuando se hizo.
3. Restaure. En Git Bash o Linux, con otro proyecto de Compose:

   ```bash
   COMPOSE_PROJECT_NAME=folio-ensayo PORT=8180 BACKUP_DIR=/copias BACKUP_PASSPHRASE_FILE=/ruta/frase CONFIRMAR=sustituir deploy/restore.sh 20261229-210000 compose
   ```

4. Arranque la aplicación y compruebe un expediente conocido con `tools/smoke.py`.
5. Solo entonces cambie el destino definitivo.

## Límites

- Entre una copia y la siguiente se pierde lo escrito. Para recuperar un instante concreto hace falta archivar el WAL de PostgreSQL, que no está configurado.
- La base se copia antes que los documentos. Un documento borrado definitivamente entre ambos pasos quedaría en la base sin su archivo.
- No hay herramienta para cambiar la clave de cifrado.
