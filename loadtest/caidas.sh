#!/usr/bin/env bash
# Para servicios a propósito mientras dura una carga y anota cuánto tarda cada uno en volver. Solo contra contenedores de prueba.
#   PROYECTO=folio-carga URL=http://127.0.0.1:8180 loadtest/caidas.sh
set -u
P=${PROYECTO:?Indique el proyecto de Compose de prueba}; URL=${URL:-http://127.0.0.1:8180}
docker() { MSYS_NO_PATHCONV=1 command docker "$@"; } # para que Git Bash no convierta las rutas del contenedor
ready() { docker exec "$P-app-1" curl -fs -m 2 http://127.0.0.1:8081/actuator/health/readiness > /dev/null 2>&1 && curl -fs -m 2 "$URL/api/auth/session" > /dev/null 2>&1; }
back() { local t0; t0=$(date +%s%3N); for _ in $(seq 240); do ready && break; sleep 0.25; done; echo "  la aplicación responde a los $(( $(date +%s%3N) - t0 )) ms"; }
say() { echo "$(date +%T) $*"; }
sleep "${ESPERA:-40}"
say "Se corta el antivirus de golpe, 15 s"; docker kill "$P-clamav-1" > /dev/null; sleep 15; docker start "$P-clamav-1" > /dev/null; back; sleep 25
say "Se corta la base de datos de golpe"; docker kill "$P-db-1" > /dev/null; docker start "$P-db-1" > /dev/null; back; sleep 30
say "Se reinicia el almacén de documentos"; docker restart -t 5 "$P-files-1" > /dev/null; back; sleep 25
say "Se corta la aplicación de golpe"; docker kill "$P-app-1" > /dev/null; docker start "$P-app-1" > /dev/null; back; sleep 30
say "Se reinicia la aplicación con orden"; docker restart -t 40 "$P-app-1" > /dev/null; back
say "Fin"
