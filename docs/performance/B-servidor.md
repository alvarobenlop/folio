# Perfil B, 2026-12-28 21:30:48

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 0,7 | 1,3 | 2,1 |
| CPU del equipo (%) | 11,3 | 19,2 | 36,1 |
| Memoria heap usada (MB) | 99,6 | 126,8 | 131,0 |
| Conexiones activas a la base de datos | 0,3 | 1,0 | 4,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 44,0 | 44,0 | 44,0 |

Pausas del recolector durante la prueba: 0,16 s. Muestras: 311, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 370 | 65.7 | 187.7 | 24.3 | (select 'EXPEDIENTE' as type, k.id, k.reference \|\| ', ' \|\| k.title title, (select display_name from clients where id = k.client_id) detail, '/expedientes/' \|\| k.id link from cases k where k. |
| 152 | 131.0 | 189.3 | 19.9 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery('pub |
| 586 | 29.7 | 139.8 | 17.4 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 1540 | 11.1 | 21.6 | 17.1 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 715 | 16.8 | 31.5 | 12.0 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 183 | 58.6 | 169.5 | 10.7 | (select 'EXPEDIENTE' as type, k.id, k.reference \|\| ', ' \|\| k.title title, (select display_name from clients where id = k.client_id) detail, '/expedientes/' \|\| k.id link from cases k where k. |
| 383 | 23.3 | 37.9 | 8.9 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 1540 | 4.8 | 8.8 | 7.5 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 54 | 129.0 | 180.9 | 7.0 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery('pub |
| 293 | 23.2 | 40.5 | 6.8 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 12444 | 0.5 | 2.0 | 6.7 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval '1 minute' stale, array(select permissio |
| 384 | 17.5 | 30.0 | 6.7 | `select * from ( select 'CITA' kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone 'Europe/Madrid')::date as day, a.type, a.status, a.location detail, a.case_id, k.referenc |
