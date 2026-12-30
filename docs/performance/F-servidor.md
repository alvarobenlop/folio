# Perfil F, 2026-12-29 19:57:02

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 3,1 | 6,8 | 7,6 |
| CPU del equipo (%) | 42,2 | 83,2 | 90,6 |
| Memoria heap usada (MB) | 113,3 | 154,6 | 160,3 |
| Conexiones activas a la base de datos | 3,2 | 9,0 | 14,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 51,0 | 51,0 | 51,0 |

Pausas del recolector durante la prueba: 0,24 s. Muestras: 236, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 2711 | 79.1 | 266.9 | 214.3 | (select $29 as type, k.id, k.reference \|\| $30 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $31 \|\| k.id link from cases k where k.deleted_at is null and |
| 971 | 207.5 | 628.7 | 201.5 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery('pub |
| 3991 | 38.4 | 285.5 | 153.2 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 2383 | 19.4 | 56.4 | 46.3 | `select d.*, k.reference case_reference, k.title case_title, c.display_name client_name, a.color area_color, u.full_name responsible_name, r.name rule_name, cu.full_name confirmed_by_name fro |
| 2383 | 18.5 | 44.3 | 44.1 | `select count(*) from deadlines d join cases k on k.id = d.case_id join clients c on c.id = k.client_id join practice_areas a on a.id = k.area_id join users u on u.id = d.responsible_id left  |
| 10683 | 3.9 | 18.8 | 42.0 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 3991 | 9.4 | 30.9 | 37.5 | `select d.id, d.case_id, k.reference case_reference, k.title case_title, d.title, d.due_on, d.status, (select full_name from users where id = d.responsible_id) responsible_name from deadlines |
| 2662 | 13.8 | 40.1 | 36.6 | `select * from ( select $26 kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone $27)::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_referenc |
| 10683 | 3.4 | 20.5 | 36.3 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 2298 | 14.5 | 40.5 | 33.3 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 64848 | 0.5 | 10.4 | 32.2 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval '1 minute' stale, array(select permissio |
| 2298 | 11.7 | 27.0 | 26.9 | `select count(*) from tasks t left join cases k on k.id = t.case_id left join clients c on c.id = coalesce(t.client_id, k.client_id) left join users u on u.id = t.assignee_id left join users  |
