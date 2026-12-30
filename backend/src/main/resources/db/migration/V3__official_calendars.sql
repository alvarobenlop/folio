-- Calendarios oficiales extraídos literalmente del anexo de las resoluciones del BOE:
--   2026: BOE-A-2025-21667 · 2027: BOE-A-2026-21254. Verificado el 2026-12-28.
-- Las fiestas locales (2 por municipio) no figuran en el BOE: las añade cada despacho.
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('3b4e0178-f170-59c5-a2f6-e43f36a13650', null, 'NACIONAL', null, 'Fiestas nacionales', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2026-01-01', 'Año Nuevo'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2026-04-03', 'Viernes Santo'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2026-05-01', 'Fiesta del Trabajo'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2026-08-15', 'Asunción de la Virgen'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2026-10-12', 'Fiesta Nacional de España'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2026-12-08', 'Inmaculada Concepción'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2026-12-25', 'Natividad del Señor'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-01-01', 'Año Nuevo'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-03-26', 'Viernes Santo'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-05-01', 'Fiesta del Trabajo'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-10-12', 'Fiesta Nacional de España'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-11-01', 'Todos los Santos'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-12-06', 'Día de la Constitución Española'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-12-08', 'Inmaculada Concepción'),
  ('3b4e0178-f170-59c5-a2f6-e43f36a13650', '2027-12-25', 'Natividad del Señor');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('26903dbf-d455-51d0-9022-4814dcccf159', null, 'AUTONOMICO', 'AN', 'Andalucía', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2026-01-06', 'Epifanía del Señor'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2026-02-28', 'Día de Andalucía'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2026-04-02', 'Jueves Santo'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2027-01-06', 'Epifanía del Señor'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2027-03-01', 'Día de Andalucía'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2027-03-25', 'Jueves Santo'),
  ('26903dbf-d455-51d0-9022-4814dcccf159', '2027-08-16', 'Lunes siguiente a asunción de la Virgen');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('635e4548-0e2d-5509-83f5-ede14099ee65', null, 'AUTONOMICO', 'AR', 'Aragón', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2026-01-06', 'Epifanía del Señor'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2026-04-02', 'Jueves Santo'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2026-04-23', 'San Jorge/Día de Aragón'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2027-01-06', 'Epifanía del Señor'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2027-03-25', 'Jueves Santo'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2027-04-23', 'San Jorge/Día de Aragón'),
  ('635e4548-0e2d-5509-83f5-ede14099ee65', '2027-08-16', 'Lunes siguiente a asunción de la Virgen');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('46968628-93b2-5da6-8c62-9cfbd5effcdb', null, 'AUTONOMICO', 'AS', 'Asturias', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2026-01-06', 'Epifanía del Señor'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2026-04-02', 'Jueves Santo'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2026-09-08', 'Día de Asturias'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2027-01-06', 'Epifanía del Señor'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2027-03-25', 'Jueves Santo'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2027-08-16', 'Lunes siguiente a asunción de la Virgen'),
  ('46968628-93b2-5da6-8c62-9cfbd5effcdb', '2027-09-08', 'Día de Asturias');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', null, 'AUTONOMICO', 'IB', 'Illes Balears', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2026-01-06', 'Epifanía del Señor'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2026-03-02', 'Lunes siguiente al Día de les Illes Balears'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2026-04-02', 'Jueves Santo'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2026-04-06', 'Lunes de Pascua'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2026-12-26', 'San Esteban'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2027-01-06', 'Epifanía del Señor'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2027-03-01', 'Día de les Illes Balears'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2027-03-25', 'Jueves Santo'),
  ('8d0dc155-493c-5e2d-97eb-b848ba4d06da', '2027-03-29', 'Lunes de Pascua');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', null, 'AUTONOMICO', 'CN', 'Canarias', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', '2026-01-06', 'Epifanía del Señor'),
  ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', '2026-04-02', 'Jueves Santo'),
  ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', '2026-05-30', 'Día de Canarias'),
  ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', '2027-01-06', 'Epifanía del Señor'),
  ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', '2027-03-25', 'Jueves Santo'),
  ('4ab2365f-58fa-56ca-b37a-c75b7e86e93e', '2027-08-16', 'Lunes siguiente a asunción de la Virgen');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', null, 'AUTONOMICO', 'CB', 'Cantabria', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2026-01-06', 'Epifanía del Señor'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2026-04-02', 'Jueves Santo'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2026-07-28', 'Día de las Instituciones de Cantabria'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2026-09-15', 'La Bien Aparecida'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2027-01-06', 'Epifanía del Señor'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2027-03-25', 'Jueves Santo'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2027-07-28', 'Día de las instituciones de Cantabria'),
  ('c7bafb5f-32dd-5ad4-8591-0474cb6d3f17', '2027-09-15', 'La Bien Aparecida');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('a5746d02-c83f-5491-ab97-dc88e17ae46e', null, 'AUTONOMICO', 'CM', 'Castilla-La Mancha', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2026-01-06', 'Epifanía del Señor'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2026-04-02', 'Jueves Santo'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2026-04-06', 'Lunes de Pascua'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2026-06-04', 'Corpus Christi'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2027-01-06', 'Epifanía del Señor'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2027-03-25', 'Jueves Santo'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2027-05-27', 'Corpus Christi'),
  ('a5746d02-c83f-5491-ab97-dc88e17ae46e', '2027-05-31', 'Día de Castilla-La Mancha');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('3f88a70c-a597-5997-8c65-cd52a3f6004a', null, 'AUTONOMICO', 'CL', 'Castilla y León', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2026-01-06', 'Epifanía del Señor'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2026-04-02', 'Jueves Santo'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2026-04-23', 'Fiesta de Castilla y León'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2027-01-06', 'Epifanía del Señor'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2027-03-25', 'Jueves Santo'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2027-04-23', 'Fiesta de Castilla y León'),
  ('3f88a70c-a597-5997-8c65-cd52a3f6004a', '2027-08-16', 'Lunes siguiente a asunción de la Virgen');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', null, 'AUTONOMICO', 'CT', 'Cataluña', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2026-01-06', 'Epifanía del Señor'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2026-04-06', 'Lunes de Pascua'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2026-06-24', 'San Juan'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2026-09-11', 'Fiesta Nacional de Cataluña'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2026-12-26', 'San Esteban'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2027-01-06', 'Epifanía del Señor'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2027-03-29', 'Lunes de Pascua'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2027-06-24', 'Día de San Juan'),
  ('d2957b23-b66e-5fe1-addc-cf5390bacc8c', '2027-09-11', 'Fiesta Nacional de Cataluña');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('7871c5f8-0057-5b09-9672-12df29cb019b', null, 'AUTONOMICO', 'EX', 'Extremadura', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2026-01-06', 'Epifanía del Señor'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2026-04-02', 'Jueves Santo'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2026-09-08', 'Día de Extremadura'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2027-01-06', 'Epifanía del Señor'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2027-03-25', 'Jueves Santo'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2027-09-08', 'Día de Extremadura'),
  ('7871c5f8-0057-5b09-9672-12df29cb019b', '2027-10-11', 'Sustitución 15 de agosto');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', null, 'AUTONOMICO', 'GA', 'Galicia', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2026-01-06', 'Epifanía del Señor'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2026-03-19', 'San José'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2026-04-02', 'Jueves Santo'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2026-06-24', 'San Juan'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2026-07-25', 'Santiago Apóstol/Día Nacional de Galicia'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2027-01-06', 'Epifanía del Señor'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2027-03-19', 'San José'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2027-03-25', 'Jueves Santo'),
  ('23158100-ada3-54e2-a8a3-4d5faccd9ab2', '2027-05-17', 'Día de las Letras Gallegas');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', null, 'AUTONOMICO', 'MD', 'Comunidad de Madrid', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2026-01-06', 'Epifanía del Señor'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2026-04-02', 'Jueves Santo'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2026-05-02', 'Fiesta de la Comunidad de Madrid'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2027-01-06', 'Epifanía del Señor'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2027-03-19', 'San José'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2027-03-25', 'Jueves Santo'),
  ('6aa4d2bd-8bb7-59e5-b92b-15d79841b4bc', '2027-08-16', 'Lunes siguiente a asunción de la Virgen');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', null, 'AUTONOMICO', 'MC', 'Región de Murcia', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2026-01-06', 'Epifanía del Señor'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2026-03-19', 'San José'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2026-04-02', 'Jueves Santo'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2026-06-09', 'Día de la Región de Murcia'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2027-01-06', 'Epifanía del Señor'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2027-03-19', 'San José'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2027-03-25', 'Jueves Santo'),
  ('edaf61d0-1dd5-5db1-b5c5-6e0e201c12ac', '2027-06-09', 'Día de la Región de Murcia');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('8abfbf8d-3ec3-5b83-a829-b103049779da', null, 'AUTONOMICO', 'NC', 'Comunidad Foral de Navarra', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2026-01-06', 'Epifanía del Señor'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2026-03-19', 'San José'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2026-04-02', 'Jueves Santo'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2026-04-06', 'Lunes de Pascua'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2026-11-02', 'Día siguiente a Todos los Santos'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2027-01-06', 'Epifanía del Señor'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2027-03-19', 'San José'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2027-03-25', 'Jueves Santo'),
  ('8abfbf8d-3ec3-5b83-a829-b103049779da', '2027-03-29', 'Lunes de Pascua');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('498c1bea-a199-5027-8257-a13a2684176e', null, 'AUTONOMICO', 'PV', 'País Vasco', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('498c1bea-a199-5027-8257-a13a2684176e', '2026-01-06', 'Epifanía del Señor'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2026-03-19', 'San José'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2026-04-02', 'Jueves Santo'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2026-04-06', 'Lunes de Pascua'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2026-07-25', 'Santiago Apóstol/Día Nacional de Galicia'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2027-01-06', 'Epifanía del Señor'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2027-03-25', 'Jueves Santo'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2027-03-29', 'Lunes de Pascua'),
  ('498c1bea-a199-5027-8257-a13a2684176e', '2027-10-07', 'Aniversario 1er Gobierno Euskadi');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('3163cb73-23e7-5a5f-9a43-021af347234f', null, 'AUTONOMICO', 'RI', 'La Rioja', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2026-01-06', 'Epifanía del Señor'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2026-04-02', 'Jueves Santo'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2026-04-06', 'Lunes de Pascua'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2026-06-09', 'Día de la Rioja'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2027-01-06', 'Epifanía del Señor'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2027-03-25', 'Jueves Santo'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2027-03-29', 'Lunes de Pascua'),
  ('3163cb73-23e7-5a5f-9a43-021af347234f', '2027-06-09', 'Día de la Rioja');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('5d1023b2-24ca-55e8-8c91-c40993916ae8', null, 'AUTONOMICO', 'VC', 'Comunitat Valenciana', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2026-01-06', 'Epifanía del Señor'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2026-03-19', 'San José'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2026-04-06', 'Lunes de Pascua'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2026-06-24', 'San Juan'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2026-10-09', 'Día de la Comunitat Valenciana'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2027-01-06', 'Epifanía del Señor'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2027-03-19', 'San José'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2027-03-29', 'Lunes de Pascua'),
  ('5d1023b2-24ca-55e8-8c91-c40993916ae8', '2027-10-09', 'Día de la Comunitat Valenciana');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('5eee165c-33dd-5a07-8d86-bba548010ef1', null, 'AUTONOMICO', 'CE', 'Ceuta', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2026-01-06', 'Epifanía del Señor'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2026-04-02', 'Jueves Santo'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2026-05-27', 'Fiesta Sacrificio-Eidul Adha'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2026-08-05', 'Nuestra Señora de África'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2026-09-02', 'Día de Ceuta'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2027-01-06', 'Epifanía del Señor'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2027-03-25', 'Jueves Santo'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2027-05-17', 'Eidul Adha-Fiesta Sacrificio'),
  ('5eee165c-33dd-5a07-8d86-bba548010ef1', '2027-08-05', 'Nuestra Señora de África');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('8dc997ff-1ec9-5af4-a08d-2611a2403112', null, 'AUTONOMICO', 'ML', 'Melilla', 'BOE-A-2025-21667 (2026) y BOE-A-2026-21254 (2027), Dirección General de Trabajo', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2026-01-06', 'Epifanía del Señor'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2026-03-20', 'Fiesta del Eid Fitr'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2026-04-02', 'Jueves Santo'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2026-05-27', 'Fiesta Sacrificio-Aid al Adha'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2026-12-07', 'Lunes siguiente al Día de la Constitución Española'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2027-01-06', 'Epifanía del Señor'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2027-03-10', 'Fiesta del Eid Fitr'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2027-03-25', 'Jueves Santo'),
  ('8dc997ff-1ec9-5af4-a08d-2611a2403112', '2027-05-17', 'Fiesta Sacrificio-Aid al Adha');
-- Fiestas insulares de Canarias (nota aclaratoria 1 de ambas resoluciones).
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('54a9c337-7da9-55cc-a6f9-d189fd511cc1', null, 'LOCAL', 'CN', 'Isla: El Hierro', 'BOE-A-2025-21667 y BOE-A-2026-21254, nota 1', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values ('54a9c337-7da9-55cc-a6f9-d189fd511cc1', '2026-09-24', 'Nuestra Señora de los Reyes'), ('54a9c337-7da9-55cc-a6f9-d189fd511cc1', '2027-09-24', 'Nuestra Señora de los Reyes');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('33668575-f4ce-5f69-a02b-1967b8c6369c', null, 'LOCAL', 'CN', 'Isla: Fuerteventura', 'BOE-A-2025-21667 y BOE-A-2026-21254, nota 1', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values ('33668575-f4ce-5f69-a02b-1967b8c6369c', '2026-09-18', 'Nuestra Señora de la Peña'), ('33668575-f4ce-5f69-a02b-1967b8c6369c', '2027-09-17', 'Nuestra Señora de la Peña');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('2e09b8c2-8b3c-5315-bbec-0d03300ae2b1', null, 'LOCAL', 'CN', 'Isla: Gran Canaria', 'BOE-A-2025-21667 y BOE-A-2026-21254, nota 1', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values ('2e09b8c2-8b3c-5315-bbec-0d03300ae2b1', '2026-09-08', 'Nuestra Señora del Pino'), ('2e09b8c2-8b3c-5315-bbec-0d03300ae2b1', '2027-09-08', 'Nuestra Señora del Pino');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('78082c3f-dee8-5e33-8cde-09af58ee6814', null, 'LOCAL', 'CN', 'Isla: La Gomera', 'BOE-A-2025-21667 y BOE-A-2026-21254, nota 1', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values ('78082c3f-dee8-5e33-8cde-09af58ee6814', '2026-10-05', 'Nuestra Señora de Guadalupe'), ('78082c3f-dee8-5e33-8cde-09af58ee6814', '2027-10-04', 'Nuestra Señora de Guadalupe');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('69f79be7-ff1b-5b66-af8b-5cd8b83161d5', null, 'LOCAL', 'CN', 'Isla: La Palma', 'BOE-A-2025-21667 y BOE-A-2026-21254, nota 1', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values ('69f79be7-ff1b-5b66-af8b-5cd8b83161d5', '2026-08-05', 'Nuestra Señora de Las Nieves'), ('69f79be7-ff1b-5b66-af8b-5cd8b83161d5', '2027-08-05', 'Nuestra Señora de Las Nieves');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('657be267-2dc1-53ee-a8ea-c5c433d2b274', null, 'LOCAL', 'CN', 'Isla: Lanzarote y La Graciosa', 'BOE-A-2025-21667 y BOE-A-2026-21254, nota 1', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values ('657be267-2dc1-53ee-a8ea-c5c433d2b274', '2026-09-15', 'Nuestra Señora de los Volcanes'), ('657be267-2dc1-53ee-a8ea-c5c433d2b274', '2027-09-15', 'Nuestra Señora de los Volcanes');
insert into holiday_calendars (id, org_id, scope, region_code, name, source, source_url, years, verified_on) values ('ad99cc1e-ad88-5090-bff7-f5866f022fff', null, 'LOCAL', 'CN', 'Isla: Tenerife', 'BOE-A-2025-21667 y BOE-A-2026-21254, nota 1', 'https://www.boe.es/diario_boe/txt.php?id=BOE-A-2026-21254', '{2026,2027}', '2026-12-28');
insert into holidays (calendar_id, day, name) values ('ad99cc1e-ad88-5090-bff7-f5866f022fff', '2026-02-02', 'Virgen de la Candelaria'), ('ad99cc1e-ad88-5090-bff7-f5866f022fff', '2027-02-02', 'Virgen de la Candelaria');
