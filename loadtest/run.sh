#!/usr/bin/env bash
# Uso: loadtest/run.sh A|B|C|D|E|smoke   Requiere la aplicación arrancada con volumen:
#   LOAD_DATA=../loadtest/data.sql backend/dev.sh --reset
cd "$(dirname "$0")" || exit 1
mkdir -p results
../backend/mvnw -f pom.xml -q -B gatling:test -Dprofile="${1:-smoke}" -Dgatling.jvmArgs="-Dprofile=${1:-smoke}" > "results/${1:-smoke}.log" 2>&1
sed -n '/---- Global Information/,/^====/p' "results/${1:-smoke}.log" | tail -60
