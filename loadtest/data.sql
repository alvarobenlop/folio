-- Volumen de un despacho grande para las pruebas de carga. Datos inventados.
-- Se ejecuta con LOAD_DATA=../loadtest/data.sql backend/dev.sh --reset
do $$
declare
  o uuid := (select org_id from memberships m join users u on u.id = m.user_id where u.email = 'diego@almenara.example' limit 1);
  staff uuid[] := (select array_agg(user_id) from memberships where org_id = o and client_id is null);
  lawyers uuid[] := (select array_agg(m.user_id) from memberships m join roles r on r.id = m.role_id where m.org_id = o and r.code in ('ADMIN', 'ABOGADO'));
  area uuid[] := (select array_agg(id) from practice_areas where org_id = o);
  st uuid[] := (select array_agg(id) from case_statuses where org_id = o and category = 'ABIERTO');
  fn text[] := array['Ana','Luis','Marta','Pedro','Lucía','Jorge','Elena','Pablo','Sara','Hugo','Inés','Óscar','Nuria','Iván','Clara','Raúl'];
  ln text[] := array['García','López','Martín','Ruiz','Navarro','Torres','Vidal','Serrano','Ortega','Molina','Castro','Rubio','Marín','Soto','Crespo','Vega','Prieto','Ibáñez'];
  tt text[] := array['Reclamación de cantidad','Divorcio de mutuo acuerdo','Despido improcedente','Recurso administrativo','Responsabilidad civil','Herencia y partición','Arrendamiento urbano','Concurso de acreedores'];
begin
  if exists (select 1 from clients where org_id = o and source = 'CARGA') then return; end if;
  create temp table c as select gen_random_uuid() id, n from generate_series(1, 5000) n;
  insert into clients (id, org_id, kind, first_name, last_name, email, phone, city, source, responsible_id, since)
    select id, o, 'PERSONA_FISICA', fn[1 + n % 16], ln[1 + n % 18] || ' ' || ln[1 + (n / 18) % 18], 'cliente' || n || '@correo.example', '6' || lpad((n * 7919 % 100000000)::text, 8, '0'), 'Madrid', 'CARGA', lawyers[1 + n % array_length(lawyers, 1)], current_date - n % 1500 from c;
  create temp table k as select gen_random_uuid() id, n from generate_series(1, 8000) n;
  insert into cases (id, org_id, year, number, reference, title, client_id, area_id, status_id, opened_on, responsible_id, court, court_number)
    select k.id, o, 2020, k.n, '2020/' || lpad(k.n::text, 5, '0'), tt[1 + k.n % 8] || ' ' || k.n, c.id, area[1 + k.n % array_length(area, 1)], st[1 + k.n % array_length(st, 1)], current_date - k.n % 700, lawyers[1 + k.n % array_length(lawyers, 1)], 'Juzgado de Primera Instancia n.º ' || (1 + k.n % 40), k.n || '/2020'
    from k join c on c.n = 1 + k.n % 5000;
  insert into case_lawyers (org_id, case_id, user_id) select o, id, staff[1 + n % array_length(staff, 1)] from k on conflict do nothing;
  insert into case_activities (org_id, case_id, type, occurred_at, title, description, user_id)
    select o, k.id, (array['LLAMADA','REUNION','CORREO','GESTION'])[1 + i % 4], now() - make_interval(hours => k.n * 3 % 9000 + i), 'Actuación ' || i, 'Se comenta la estrategia, los plazos y la documentación pendiente del asunto.', staff[1 + (k.n + i) % array_length(staff, 1)] from k, generate_series(1, 5) i;
  insert into tasks (org_id, title, case_id, assignee_id, priority, status, due_on)
    select o, (array['Revisar documentación','Llamar al cliente','Preparar escrito','Enviar presupuesto'])[1 + n % 4] || ' ' || n, k.id, staff[1 + n % array_length(staff, 1)], 'MEDIA', case when n % 3 = 0 then 'PENDIENTE' else 'COMPLETADA' end, current_date + (n % 120 - 40)
    from generate_series(1, 20000) g(n) join k using (n) union all
    select o, 'Tarea ' || k.n || '.' || i, k.id, staff[1 + (k.n + i) % array_length(staff, 1)], 'BAJA', 'COMPLETADA', current_date - k.n % 300 from k, generate_series(1, 2) i;
  insert into deadlines (org_id, case_id, title, due_on, responsible_id, status, confirmed_by, confirmed_at)
    select o, id, 'Plazo ' || n, current_date + (n % 200 - 100), lawyers[1 + n % array_length(lawyers, 1)], case when n % 200 < 100 then 'CUMPLIDO' else 'CONFIRMADO' end, lawyers[1], now() from k where n <= 6000;
  insert into appointments (org_id, title, type, starts_at, ends_at, case_id, user_id)
    select o, 'Cita ' || n, 'REUNION', date_trunc('hour', now()) + make_interval(hours => (n % 8000) - 4000), date_trunc('hour', now()) + make_interval(hours => (n % 8000) - 3999), id, staff[1 + n % array_length(staff, 1)] from k where n <= 5000;
  insert into time_entries (org_id, case_id, user_id, worked_on, minutes, activity_type, description, rate, amount)
    select o, k.id, staff[1 + (k.n + i) % array_length(staff, 1)], current_date - (k.n + i) % 600, 30, 'Estudio', 'Estudio', 100, 50 from k, generate_series(1, 5) i;
  create temp table d as select gen_random_uuid() id, gen_random_uuid() v, n from generate_series(1, 4000) n;
  insert into documents (id, org_id, case_id, name, category, created_by, created_at) select d.id, o, k.id, 'Contrato ' || d.n, 'CONTRATO', lawyers[1 + d.n % array_length(lawyers, 1)], now() - make_interval(hours => d.n) from d join k using (n);
  insert into document_versions (id, org_id, document_id, version_no, storage_key, file_name, mime, size_bytes, sha256, scan_status, text_status, page_count)
    select v, o, id, 1, 'carga/' || v, 'contrato.txt', 'text/plain', 1000, repeat('0', 64), 'LIMPIO', 'COMPLETADO', 1 from d;
  insert into document_chunks (org_id, document_id, version_id, page, ordinal, embedding_model, embedding, content)
    select o, d.id, d.v, i, i, 'lexico-local-256', (select array_agg((random() * 0.12)::real) from generate_series(1, 256 + 0 * d.n * i)), 'Cláusula ' || i || '. El precio del encargo ' || d.n || ' es de ' || (d.n * 13 % 9000) || ' euros. El incumplimiento devengará una penalización. ' || repeat('Las partes acuerdan someterse a los juzgados de Madrid para resolver cualquier controversia. ', 6) from d, generate_series(1, 5) i;
  insert into invoices (org_id, series, year, number, full_number, client_id, case_id, issue_date, due_date, status, customer_name, subtotal, vat_amount, total, paid_amount)
    select o, 'C', 2020, k.n, 'C2020/' || lpad(k.n::text, 4, '0'), s.client_id, k.id, current_date - k.n % 500, current_date - k.n % 500 + 30, case when k.n % 5 = 0 then 'EMITIDA' else 'PAGADA' end, 'Cliente ' || k.n, 500, 105, 605, case when k.n % 5 = 0 then 0 else 605 end from k join cases s on s.id = k.id where k.n <= 4000;
end $$;
analyze;
