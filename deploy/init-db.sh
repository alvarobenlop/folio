#!/bin/sh
# Se ejecuta una vez, con la base recién creada. Ningún papel que use la aplicación es superusuario:
# el propietario solo migra, y el de la aplicación, además, no puede saltarse el aislamiento entre despachos.
set -e
psql -v ON_ERROR_STOP=1 -U postgres -v o="$DB_OWNER_USER" -v op="$DB_OWNER_PASSWORD" -v u="$DB_APP_USER" -v p="$DB_APP_PASSWORD" <<'SQL'
create role :"o" login password :'op' nosuperuser nobypassrls nocreatedb nocreaterole;
create role :"u" login password :'p' nosuperuser nobypassrls nocreatedb nocreaterole;
create database folio owner :"o";
revoke connect on database folio from public;
grant connect on database folio to :"u";
-- El superusuario se queda sin contraseña: solo se entra desde dentro del contenedor, para las copias.
alter role postgres password null;
SQL
