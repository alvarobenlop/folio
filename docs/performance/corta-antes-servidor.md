# Perfil corta, 2026-12-28 21:00:57

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 1,1 | 2,2 | 2,5 |
| CPU del equipo (%) | 24,3 | 30,7 | 42,8 |
| Memoria heap usada (MB) | 100,5 | 130,4 | 131,4 |
| Conexiones activas a la base de datos | 2,0 | 5,0 | 6,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 41,0 | 41,0 | 41,0 |

Pausas del recolector durante la prueba: 0,07 s. Muestras: 65, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 615 | 159.2 | 335.1 | 97.9 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 306 | 163.3 | 331.3 | 50.0 | `select c.id, c.reference, c.title, c.client_id, k.display_name client_name, a.name area_name, a.color area_color, c.status_id, s.name status_name, s.category status_category, c.responsible_i |
| 136 | 193.4 | 295.7 | 26.3 | `select * from ( select $20 kind, a.id, a.title, a.starts_at, a.ends_at, (a.starts_at at time zone $21)::date as day, a.type, a.status, a.location detail, a.case_id, k.reference case_referenc |
| 274 | 48.2 | 102.8 | 13.2 | `select c.id, c.kind, c.display_name, c.tax_id, c.email, c.phone, c.city, c.status, c.responsible_id, u.full_name responsible_name, c.since, (select count(*) from cases k join case_statuses s |
| 254 | 32.3 | 140.6 | 8.2 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 133 | 59.5 | 167.7 | 7.9 | (select $29 as type, k.id, k.reference \|\| $30 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $31 \|\| k.id link from cases k where k.deleted_at is null and |
| 55 | 99.9 | 145.4 | 5.5 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($13, |
| 616 | 5.7 | 11.2 | 3.5 | `select count(*) from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id join users u on u.id = c.responsible_id |
| 114 | 26.1 | 33.0 | 3.0 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 104 | 27.2 | 34.2 | 2.8 | `select x.id, x.case_id, k.reference case_reference, x.type, x.title, x.occurred_at, u.full_name user_name, x.origin from case_activities x join cases k on k.id = x.case_id left join users u  |
| 67 | 35.6 | 51.1 | 2.4 | (select $22 as type, k.id, k.reference \|\| $23 \|\| k.title title, (select display_name from clients where id = k.client_id) detail, $24 \|\| k.id link from cases k where k.deleted_at is null and |
| 68 | 34.6 | 42.0 | 2.4 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
