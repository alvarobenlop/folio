#!/usr/bin/env bash
# Uso: ./run-tests.sh [patrón]   Ejecuta las pruebas del backend y resume el resultado.
cd "$(dirname "$0")/backend" && mkdir -p target && rm -rf target/surefire-reports && ./mvnw -o -q -B test ${1:+-Dtest="$1" -Dsurefire.failIfNoSpecifiedTests=false} > target/test.log 2>&1
grep -E "COMPILATION|ERROR.*\.java" target/test.log | sort -u | head -20
if grep -qs "failure threshold" target/surefire-reports/*.txt; then
  grep -h "Caused by" target/surefire-reports/*.txt | cut -c1-500 | sort -u | tail -4
else
  grep -hE "^Tests run|<<<|^java\.|^org\.|^tools\.|^es\.folio.*Exception|Esperado|^Caused by|^  ?at es\.folio.*IT\.|Expecting|to contain|but was" target/surefire-reports/*.txt | cut -c1-420 | head -${LINES_MAX:-70}
fi
