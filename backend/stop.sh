#!/usr/bin/env bash
# Para la aplicación local, la que escucha en el puerto de gestión 8081, y el PostgreSQL embebido de esta carpeta.
cd "$(dirname "$0")" || exit 1
pidfile=data/pg/postmaster.pid
app=$(netstat -ano 2>/dev/null | awk '/127.0.0.1:8081 .*LISTEN/ {print $5; exit}')
pg=$(head -1 "$pidfile" 2>/dev/null)
if command -v taskkill > /dev/null; then
  [ -n "$app" ] && taskkill //PID "$app" //F > /dev/null 2>&1
  sleep 1
  [ -n "$pg" ] && taskkill //PID "$pg" //T //F > /dev/null 2>&1
else
  [ -n "$pg" ] && kill -INT "$pg"
fi
rm -f "$pidfile"
