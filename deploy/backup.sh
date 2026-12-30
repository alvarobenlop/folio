#!/usr/bin/env bash
# Copia cifrada de la base de datos y de los documentos. Prográmela a diario y guarde el resultado fuera del servidor.
#
#   Con docker-compose, desde la raíz del repositorio:
#     BACKUP_DIR=/copias BACKUP_PASSPHRASE_FILE=/ruta/frase deploy/backup.sh compose
#   Con PostgreSQL instalado aparte (usa las variables PGHOST, PGUSER... de pg_dump y la carpeta STORAGE_PATH):
#     BACKUP_DIR=/copias BACKUP_PASSPHRASE_FILE=/ruta/frase STORAGE_PATH=/datos/files deploy/backup.sh
#
# Restaurar: deploy/restore.sh. Sin APP_SECRET_KEY no se recuperan ni los documentos ni los secretos cifrados: guárdela aparte.
set -euo pipefail
: "${BACKUP_DIR:?}" "${BACKUP_PASSPHRASE_FILE:?}" "${PGDATABASE:=folio}"
export PGDATABASE
stamp=$(date +%Y%m%d-%H%M%S)
seal() { gpg --batch --yes --symmetric --cipher-algo AES256 --pinentry-mode loopback --passphrase-file "$BACKUP_PASSPHRASE_FILE" -o "$1"; }
if [ "${1:-}" = compose ]; then
  # En Git Bash, sin la variable, las rutas del contenedor se convierten en rutas de Windows.
  dc() { MSYS_NO_PATHCONV=1 docker compose --env-file .env -f deploy/docker-compose.yml "$@"; }
  dump() { dc exec -T db pg_dump -U postgres --format=custom folio; }
  docs() { dc exec -T files tar -C /data -cf - .; }
else
  dump() { pg_dump --format=custom "$PGDATABASE"; }
  docs() { tar -C "${STORAGE_PATH:?Indique la carpeta de documentos}" -cf - .; }
fi
umask 077
# Primero la base y después los documentos: así ningún documento anotado en la copia puede faltar en ella.
dump | seal "$BACKUP_DIR/folio-$stamp.dump.gpg"
docs | seal "$BACKUP_DIR/folio-$stamp-documentos.tar.gpg"
(cd "$BACKUP_DIR" && sha256sum "folio-$stamp.dump.gpg" "folio-$stamp-documentos.tar.gpg" > "folio-$stamp.sha256")
find "$BACKUP_DIR" -maxdepth 1 -name 'folio-*' -mtime "+${BACKUP_KEEP_DAYS:-30}" -delete
echo "$stamp"
