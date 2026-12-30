# Perfil corta, 2026-12-28 21:04:32

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 1,6 | 2,1 | 19,2 |
| CPU del equipo (%) | 17,0 | 22,3 | 49,0 |
| Memoria heap usada (MB) | 91,6 | 115,3 | 119,2 |
| Conexiones activas a la base de datos | 1,1 | 3,0 | 4,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 37,0 | 37,0 | 37,0 |

Pausas del recolector durante la prueba: 0,09 s. Muestras: 65, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 139 | 222.5 | 368.2 | 30.9 | `select * from ( select $20 kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone $21)::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_referenc |
| 150 | 63.3 | 175.1 | 9.5 | (select $29 as type, k.id, k.reference \|\| $30 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $31 \|\| k.id link from cases k where k.deleted_at is null and |
| 648 | 12.3 | 20.0 | 8.0 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 219 | 29.9 | 135.9 | 6.5 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 55 | 106.9 | 174.6 | 5.9 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($13, |
| 310 | 18.8 | 30.0 | 5.8 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 87 | 55.4 | 171.1 | 4.8 | (select $22 as type, k.id, k.reference \|\| $23 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $24 \|\| k.id link from cases k where k.deleted_at is null and |
| 648 | 5.1 | 8.0 | 3.3 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 127 | 25.9 | 35.3 | 3.3 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 114 | 26.8 | 37.0 | 3.1 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 5081 | 0.5 | 2.9 | 2.7 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval $3 stale, array(select permission from r |
| 138 | 19.5 | 26.0 | 2.7 | `select d.*, k.reference case_reference, k.title case_title, c.display_name client_name, a.color area_color, u.full_name responsible_name, r.name rule_name, cu.full_name confirmed_by_name fro |
