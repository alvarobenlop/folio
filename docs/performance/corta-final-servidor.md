# Perfil corta, 2026-12-29 21:18:37

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 1,3 | 2,2 | 2,5 |
| CPU del equipo (%) | 28,8 | 32,9 | 44,0 |
| Memoria heap usada (MB) | 149,3 | 212,9 | 223,8 |
| Conexiones activas a la base de datos | 1,1 | 3,0 | 4,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 54,0 | 54,0 | 54,0 |

Pausas del recolector durante la prueba: 0,04 s. Muestras: 64, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 142 | 56.4 | 157.8 | 8.0 | (select $29 as type, k.id, k.reference \|\| $30 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $31 \|\| k.id link from cases k where k.deleted_at is null and |
| 236 | 32.6 | 151.8 | 7.7 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 639 | 11.5 | 24.3 | 7.4 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 293 | 16.9 | 30.6 | 5.0 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 122 | 32.6 | 141.9 | 4.0 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 73 | 54.4 | 153.5 | 4.0 | (select $22 as type, k.id, k.reference \|\| $23 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $24 \|\| k.id link from cases k where k.deleted_at is null and |
| 129 | 25.3 | 36.9 | 3.3 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 145 | 22.1 | 47.3 | 3.2 | `select * from ( select $26 kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone $27)::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_referenc |
| 639 | 5.0 | 9.0 | 3.2 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 5030 | 0.5 | 2.8 | 2.7 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval '1 minute' stale, array(select permissio |
| 80 | 33.0 | 45.8 | 2.6 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 139 | 18.6 | 26.9 | 2.6 | `select d.*, k.reference case_reference, k.title case_title, c.display_name client_name, a.color area_color, u.full_name responsible_name, r.name rule_name, cu.full_name confirmed_by_name fro |
