# Perfil E, 2026-12-29 19:48:02

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 0,6 | 1,2 | 8,1 |
| CPU del equipo (%) | 8,1 | 11,8 | 27,0 |
| Memoria heap usada (MB) | 107,4 | 142,2 | 147,6 |
| Conexiones activas a la base de datos | 0,4 | 2,0 | 3,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 40,0 | 40,0 | 41,0 |

Pausas del recolector durante la prueba: 0,41 s. Muestras: 904, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 1129 | 59.0 | 174.4 | 66.6 | (select $29 as type, k.id, k.reference \|\| $30 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $31 \|\| k.id link from cases k where k.deleted_at is null and |
| 418 | 110.8 | 170.4 | 46.3 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($13, |
| 1695 | 26.7 | 140.7 | 45.3 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 4533 | 10.0 | 20.1 | 45.2 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 2101 | 15.3 | 32.6 | 32.2 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 564 | 53.1 | 166.9 | 30.0 | (select $22 as type, k.id, k.reference \|\| $23 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $24 \|\| k.id link from cases k where k.deleted_at is null and |
| 191 | 106.2 | 172.0 | 20.3 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($12, |
| 983 | 20.2 | 35.3 | 19.8 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 4533 | 4.4 | 8.2 | 19.8 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 1081 | 16.4 | 26.4 | 17.7 | `select * from ( select $26 kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone $27)::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_referenc |
| 36345 | 0.5 | 2.4 | 17.6 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval $3 stale, array(select permission from r |
| 797 | 20.8 | 36.5 | 16.6 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
