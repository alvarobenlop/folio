# Perfil C, 2026-12-28 21:41:26

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 1,1 | 1,7 | 2,2 |
| CPU del equipo (%) | 15,8 | 25,1 | 41,6 |
| Memoria heap usada (MB) | 99,3 | 126,3 | 134,5 |
| Conexiones activas a la base de datos | 0,6 | 2,0 | 4,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 1,0 |
| Hilos vivos | 47,1 | 48,0 | 48,0 |

Pausas del recolector durante la prueba: 0,24 s. Muestras: 311, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 735 | 58.0 | 166.4 | 42.7 | (select 'EXPEDIENTE' as type, k.id, k.reference \|\| ', ' \|\| k.title title, (select display_name from clients where id = k.client_id) detail, '/expedientes/' \|\| k.id link from cases k where k. |
| 1143 | 28.0 | 137.1 | 32.0 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 290 | 109.1 | 157.0 | 31.6 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery('pub |
| 3061 | 9.9 | 21.1 | 30.2 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 1487 | 15.3 | 31.3 | 22.8 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 380 | 53.6 | 149.7 | 20.4 | (select 'EXPEDIENTE' as type, k.id, k.reference \|\| ', ' \|\| k.title title, (select display_name from clients where id = k.client_id) detail, '/expedientes/' \|\| k.id link from cases k where k. |
| 146 | 105.0 | 160.5 | 15.3 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery('pub |
| 667 | 21.1 | 36.5 | 14.1 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 3061 | 4.5 | 8.2 | 13.7 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 24935 | 0.5 | 2.6 | 13.2 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval '1 minute' stale, array(select permissio |
| 792 | 16.0 | 27.3 | 12.7 | `select * from ( select 'CITA' kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone 'Europe/Madrid')::date as day, a.type, a.status, a.location detail, a.case_id, k.referenc |
| 530 | 21.1 | 39.6 | 11.2 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
