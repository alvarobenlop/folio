# Perfil G, 2026-12-29 21:16:14

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 5,3 | 6,5 | 6,5 |
| CPU del equipo (%) | 20,6 | 36,6 | 36,6 |
| Memoria heap usada (MB) | 152,1 | 198,1 | 198,1 |
| Conexiones activas a la base de datos | 0,0 | 0,0 | 0,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 48,7 | 54,0 | 54,0 |

Pausas del recolector durante la prueba: 0,01 s. Muestras: 3, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 110 | 29.6 | 90.4 | 3.3 | `with visible as materialized (select d.id, d.name, d.case_id, d.created_at from documents d where d.deleted_at is null and d.status = $8 and (d.created_by = $1 or (d.case_id is null and d.cl |
| 10 | 69.2 | 116.3 | 0.7 | `with visible as materialized (select d.id, d.name, d.case_id, d.created_at from documents d where d.deleted_at is null and d.status = $7 and (d.created_by = $1 or (d.case_id is null and d.cl |
| 131 | 0.6 | 3.8 | 0.1 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval $3 stale, array(select permission from r |
| 120 | 0.4 | 1.6 | 0.0 | `insert into ai_conversations (user_id, case_id, title) values ($1, $2, $3) returning id |
| 120 | 0.3 | 2.2 | 0.0 | `insert into ai_messages (conversation_id, role, content) values ($1, $3, $2) |
| 120 | 0.2 | 1.4 | 0.0 | `insert into ai_requests (origin, provider, model, action, tool, case_id, status, anonymized, replaced_items, input_tokens, output_tokens, duration_ms, error) values ($13, $1, $2, $3, $4, $5, |
| 120 | 0.1 | 0.7 | 0.0 | `insert into ai_messages (conversation_id, role, content, sources, tools, created_at) values ($1, $5, $2, $3::jsonb, $4::jsonb, now() + interval $6) |
| 1 | 12.4 | 12.4 | 0.0 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 1 | 10.6 | 10.6 | 0.0 | `select count(*) from tasks t left join cases k on k.id = t.case_id left join clients c on c.id = coalesce(t.client_id, k.client_id) left join users u on u.id = t.assignee_id left join users  |
| 854 | 0.0 | 0.1 | 0.0 | `select set_config($4, $1, $5), set_config($6, $2, $7), set_config($8, $3, $9) |
| 240 | 0.0 | 0.0 | 0.0 | `select ai_provider, ai_anonymize from organizations where id = $1 |
| 1 | 1.0 | 1.0 | 0.0 | update document_versions set text_status = $1 where text_status = $2 and created_at < now() - interval $3 |
