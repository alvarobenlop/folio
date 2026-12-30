#!/usr/bin/env bash
# Carga contra los contenedores de Folio, con sus propias métricas. Solo sobre un proyecto de prueba, desde la raíz del repositorio:
#   export COMPOSE_PROJECT_NAME=folio-carga
#   f="-f deploy/docker-compose.yml -f deploy/docker-compose.demo.yml -f loadtest/docker-compose.carga.yml"
#   docker compose --env-file .env $f up --build -d
#   docker compose --env-file .env $f exec -T db psql -U postgres -c "alter role postgres password '...'"
#   docker compose --env-file .env $f exec -T db psql -U postgres -d folio -c "create extension if not exists pg_stat_statements"
#   docker compose --env-file .env $f exec -T db psql -U postgres -d folio < loadtest/data.sql
#   DEMO_PASSWORD=... PGPASSWORD=... loadtest/docker.sh funciones
# Perfiles: corta, funciones, limite, G, caidas (con loadtest/caidas.sh a la vez) y resistencia. Después: loadtest/consistencia.sql y python loadtest/estres.py
set -euo pipefail
: "${DEMO_PASSWORD:?}" "${PGPASSWORD:?}"
p=${1:?Indique el perfil}; name=docker-$p; shift
cd "$(dirname "$0")"; mkdir -p results
# Dos cargas a la vez falsean la medida.
mkdir results/.en-marcha 2>/dev/null || { echo "Ya hay una carga en marcha. Si no es así, borre loadtest/results/.en-marcha" >&2; exit 1; }
args="-Dprofile=$p -DbaseUrl=${URL:-http://127.0.0.1:8180} -DmetricsUrl=http://127.0.0.1:8181/actuator/prometheus -DpgUrl=jdbc:postgresql://127.0.0.1:55432/folio $*"
while true; do echo "$(date +%s) $(docker stats --no-stream --format '{{.Name}}={{.MemUsage}}={{.CPUPerc}}' | tr '\n' ';')"; sleep 3; done > "results/$name-docker.txt" 2>/dev/null &
stats=$!
trap 'kill $stats 2>/dev/null || true; rmdir results/.en-marcha' EXIT
# shellcheck disable=SC2086
../backend/mvnw -f pom.xml -q -B gatling:test $args -Dgatling.jvmArgs="$(echo "$args" | sed 's/ -D/,-D/g')" > "results/$name.log" 2>&1 || echo "Algún objetivo no se ha cumplido, o la prueba ha fallado: vea results/$name.log" >&2
mv "results/$p.md" "results/$name.md"; mv "results/$p-servidor.csv" "results/$name-servidor.csv"
sed -n '/---- Global Information/,/^====/p' "results/$name.log" | tail -60
