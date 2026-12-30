# Perfil G, 2026-12-29 19:48:49

| Servidor | Media | P95 | Máximo |
|---|---|---|---|
| CPU de la aplicación (%) | 11,0 | 29,3 | 29,3 |
| CPU del equipo (%) | 36,1 | 59,0 | 59,0 |
| Memoria heap usada (MB) | 97,9 | 120,9 | 120,9 |
| Conexiones activas a la base de datos | 4,5 | 16,0 | 16,0 |
| Peticiones esperando conexión | 0,0 | 0,0 | 0,0 |
| Hilos vivos | 43,0 | 48,0 | 48,0 |

Pausas del recolector durante la prueba: 0,02 s. Muestras: 4, cada 2 s.

## Consultas con más tiempo total

| Llamadas | Media (ms) | Máx. (ms) | Total (s) | Consulta |
|---|---|---|---|---|
| 110 | 223.0 | 421.2 | 24.5 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($13, |
| 10 | 171.1 | 349.4 | 1.7 | `select ch.id, ch.document_id, d.name document_name, d.case_id, k.reference case_reference, ch.page, ch.content, ch.embedding, ch.embedding_model, ts_rank_cd(ch.tsv, websearch_to_tsquery($12, |
| 131 | 0.6 | 3.0 | 0.1 | `select s.id, s.user_id, s.org_id, u.full_name, u.email, r.code role_code, r.id role_id, m.client_id, s.mfa_pending, s.last_seen_at < now() - interval $3 stale, array(select permission from r |
| 120 | 0.3 | 8.2 | 0.0 | `insert into ai_requests (origin, provider, model, action, tool, case_id, status, anonymized, replaced_items, input_tokens, output_tokens, duration_ms, error) values ($13, $1, $2, $3, $4, $5, |
| 120 | 0.3 | 0.9 | 0.0 | `insert into ai_conversations (user_id, case_id, title) values ($1, $2, $3) returning id |
| 120 | 0.2 | 0.7 | 0.0 | `insert into ai_messages (conversation_id, role, content) values ($1, $3, $2) |
| 120 | 0.1 | 0.5 | 0.0 | `insert into ai_messages (conversation_id, role, content, sources, tools, created_at) values ($1, $5, $2, $3::jsonb, $4::jsonb, now() + interval $6) |
| 1 | 13.0 | 13.0 | 0.0 | `select t.id, t.title, t.description, t.case_id, k.reference case_reference, k.title case_title, t.client_id, c.display_name client_name, t.assignee_id, u.full_name assignee_name, t.priority, |
| 1 | 10.6 | 10.6 | 0.0 | `select count(*) from tasks t left join cases k on k.id = t.case_id left join clients c on c.id = coalesce(t.client_id, k.client_id) left join users u on u.id = t.assignee_id left join users  |
| 852 | 0.0 | 0.0 | 0.0 | `select set_config($4, $1, $5), set_config($6, $2, $7), set_config($8, $3, $9) |
| 240 | 0.0 | 0.0 | 0.0 | `select ai_provider, ai_anonymize from organizations where id = $1 |
| 120 | 0.0 | 0.0 | 0.0 | `select tool from ai_tool_permissions where role_id = $1 and not allowed |
