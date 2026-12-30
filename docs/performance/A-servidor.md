# Perfil A, 2026-12-28 21:20:10

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 0,4 | 0,9 | 1,6 |
| CPU del equipo (%) | 7,2 | 15,5 | 30,9 |
| Memoria heap usada (MB) | 98,2 | 125,1 | 129,8 |
| Conexiones activas a la base de datos | 0,2 | 1,0 | 2,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 41,8 | 42,0 | 42,0 |

Pausas del recolector durante la prueba: 0,14 s. Muestras: 311, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 96 | 137.0 | 175.8 | 13.2 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($13, |
| 183 | 70.1 | 174.1 | 12.8 | (select $29 as type, k.id, k.reference \|\| $30 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $31 \|\| k.id link from cases k where k.deleted_at is null and |
| 283 | 31.8 | 142.6 | 9.0 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 788 | 11.4 | 21.8 | 9.0 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 113 | 62.5 | 165.6 | 7.1 | (select $22 as type, k.id, k.reference \|\| $23 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $24 \|\| k.id link from cases k where k.deleted_at is null and |
| 345 | 17.7 | 31.0 | 6.1 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 788 | 5.0 | 8.4 | 3.9 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 156 | 23.8 | 37.2 | 3.7 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 151 | 23.6 | 40.8 | 3.6 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 6234 | 0.6 | 2.3 | 3.5 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval '1 minute' stale, array(select permissio |
| 185 | 18.1 | 29.9 | 3.4 | `select * from ( select $26 kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone $27)::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_referenc |
| 28 | 107.6 | 152.9 | 3.0 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($12, |
