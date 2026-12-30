#!/usr/bin/env bash
# Restaura una copia de deploy/backup.sh. SUSTITUYE los datos del destino: ensáyelo antes en un entorno aparte.
#
#   BACKUP_DIR=/copias BACKUP_PASSPHRASE_FILE=/ruta/frase CONFIRMAR=sustituir deploy/restore.sh 20261229-210000 [compose]
#
# Para ensayar sin tocar lo que ya funciona, use otro proyecto de Compose, con sus propios volúmenes:
#   COMPOSE_PROJECT_NAME=folio-ensayo PORT=8180 ... deploy/restore.sh 20261229-210000 compose
# Después arranque la aplicación con la misma APP_SECRET_KEY que tenía al hacer la copia.
set -euo pipefail
: "${BACKUP_DIR:?}" "${BACKUP_PASSPHRASE_FILE:?}" "${PGDATABASE:=folio}" "${1:?Indique la copia, por ejemplo 20261229-210000}"
export PGDATABASE
stamp=$1
[ "${CONFIRMAR:-}" = sustituir ] || { echo "Se sustituirán la base y los documentos del destino. Repita con CONFIRMAR=sustituir" >&2; exit 2; }
(cd "$BACKUP_DIR" && sha256sum -c "folio-$stamp.sha256")
open() { gpg --batch --quiet --decrypt --pinentry-mode loopback --passphrase-file "$BACKUP_PASSPHRASE_FILE" "$1"; }
if [ "${2:-}" = compose ]; then
  # En Git Bash, sin la variable, las rutas del contenedor se convierten en rutas de Windows.
  dc() { MSYS_NO_PATHCONV=1 docker compose --env-file .env -f deploy/docker-compose.yml "$@"; }
  dc stop app
  dc up -d --wait db files
  open "$BACKUP_DIR/folio-$stamp.dump.gpg" | dc exec -T db pg_restore -U postgres --clean --if-exists --single-transaction -d folio
  open "$BACKUP_DIR/folio-$stamp-documentos.tar.gpg" | dc exec -T files tar -C /data -xf -
  dc restart files
else
  open "$BACKUP_DIR/folio-$stamp.dump.gpg" | pg_restore --clean --if-exists --single-transaction -d "$PGDATABASE"
  mkdir -p "${STORAGE_PATH:?Indique la carpeta de documentos}"
  open "$BACKUP_DIR/folio-$stamp-documentos.tar.gpg" | tar -C "$STORAGE_PATH" -xf -
fi
echo "Restaurada la copia $stamp. Arranque la aplicación y compruébela con tools/smoke.py"
