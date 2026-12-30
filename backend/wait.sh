#!/usr/bin/env bash
# Espera hasta 55 s a que la aplicación local esté lista. El puerto web abre antes de que acaben de cargarse los datos de demostración;
# el estado de disponibilidad solo es «UP» cuando ya han terminado.
for i in $(seq 1 55); do curl -s -m 2 http://127.0.0.1:8081/actuator/health/readiness | grep -q '"UP"' && { echo "lista en $i s"; exit 0; }; sleep 1; done
echo "no responde" >&2; exit 1
