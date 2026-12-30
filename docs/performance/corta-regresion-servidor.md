# Perfil corta, 2026-12-29 21:06:34

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 1,4 | 2,4 | 2,9 |
| CPU del equipo (%) | 34,9 | 63,2 | 88,3 |
| Memoria heap usada (MB) | 106,6 | 134,2 | 141,1 |
| Conexiones activas a la base de datos | 1,5 | 4,0 | 5,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 54,0 | 54,0 | 54,0 |

Pausas del recolector durante la prueba: 0,07 s. Muestras: 64, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 55 | 560.7 | 1403.8 | 30.8 | `with visible as materialized (select d.id, d.name, d.case_id, d.created_at, k.reference from documents d left join cases k on k.id = d.case_id where d.deleted_at is null and d.status = 'ACTI |
| 37 | 471.4 | 1963.1 | 17.4 | `with visible as materialized (select d.id, d.name, d.case_id, d.created_at, k.reference from documents d left join cases k on k.id = d.case_id where d.deleted_at is null and d.status = $12 a |
| 147 | 60.6 | 169.5 | 8.9 | (select $29 as type, k.id, k.reference \|\| $30 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $31 \|\| k.id link from cases k where k.deleted_at is null and |
| 629 | 11.6 | 27.5 | 7.3 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 208 | 31.7 | 140.3 | 6.6 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 289 | 17.9 | 35.0 | 5.2 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 95 | 51.4 | 149.6 | 4.9 | (select $22 as type, k.id, k.reference \|\| $23 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $24 \|\| k.id link from cases k where k.deleted_at is null and |
| 146 | 26.1 | 41.7 | 3.8 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 629 | 5.1 | 10.6 | 3.2 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 107 | 29.1 | 140.2 | 3.1 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 146 | 21.3 | 56.8 | 3.1 | `select * from ( select $26 kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone $27)::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_referenc |
| 141 | 19.8 | 37.2 | 2.8 | `select d.*, k.reference case_reference, k.title case_title, c.display_name client_name, a.color area_color, u.full_name responsible_name, r.name rule_name, cu.full_name confirmed_by_name fro |
