# Perfil D, 2026-12-28 21:49:34

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 3,9 | 8,1 | 9,6 |
| CPU del equipo (%) | 42,2 | 77,9 | 94,1 |
| Memoria heap usada (MB) | 102,6 | 127,6 | 133,4 |
| Conexiones activas a la base de datos | 2,8 | 8,0 | 13,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 48,0 | 48,0 | 48,0 |

Pausas del recolector durante la prueba: 0,45 s. Muestras: 236, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 1980 | 80.6 | 436.0 | 159.7 | (select 'EXPEDIENTE' as type, k.id, k.reference \|\| ', ' \|\| k.title title, (select display_name from clients where id = k.client_id) detail, '/expedientes/' \|\| k.id link from cases k where k. |
| 2977 | 40.0 | 407.6 | 119.1 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 7928 | 12.8 | 46.4 | 101.8 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 3898 | 20.0 | 57.9 | 78.1 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 911 | 70.9 | 282.6 | 64.6 | (select 'EXPEDIENTE' as type, k.id, k.reference \|\| ', ' \|\| k.title title, (select display_name from clients where id = k.client_id) detail, '/expedientes/' \|\| k.id link from cases k where k. |
| 1732 | 27.7 | 81.7 | 47.9 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 1527 | 30.8 | 88.3 | 47.1 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 307 | 151.8 | 553.5 | 46.6 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery('pub |
| 7928 | 5.5 | 19.2 | 43.2 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 1964 | 20.2 | 37.5 | 39.7 | `select * from ( select 'CITA' kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone 'Europe/Madrid')::date as day, a.type, a.status, a.location detail, a.case_id, k.referenc |
| 64810 | 0.6 | 16.9 | 35.9 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval '1 minute' stale, array(select permissio |
| 1744 | 20.3 | 46.9 | 35.3 | `select d.*, k.reference case_reference, k.title case_title, c.display_name client_name, a.color area_color, u.full_name responsible_name, r.name rule_name, cu.full_name confirmed_by_name fro |
