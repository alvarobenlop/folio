#!/usr/bin/env bash
# Arranca la aplicación local. Con --reset borra antes los datos de desarrollo de backend/data.
cd "$(dirname "$0")" || exit 1
if curl -s -o /dev/null -m 2 http://127.0.0.1:8080/; then
  echo "Ya hay algo escuchando en el puerto 8080. Ciérrelo antes de arrancar Folio." >&2
  exit 1
fi
[ "$1" = "--reset" ] && rm -rf ./data
# Las pruebas automáticas usan un mismo usuario desde varios navegadores a la vez.
export RATE_LIMIT_PER_MINUTE="${RATE_LIMIT_PER_MINUTE:-6000}"
exec ./mvnw -q -B spring-boot:test-run
