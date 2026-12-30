-- Tras una prueba de estrés: nada duplicado, perdido, a medias ni cruzado entre despachos. Solo lee. Todas las filas deben decir «t».
--   docker exec -i folio-carga-db-1 psql -U postgres -d folio < loadtest/consistencia.sql
\pset footer off
with inv as (select * from invoices where number is not null),
     k as (select c.id, c.org_id, c.title from cases c where c.title like 'Asunto %' and c.year = extract(year from now()))
select n as "Comprobación", real as "Encontrado", esperado as "Esperado", real = esperado as "Bien" from (
  select 1 o, 'Huecos en la numeración de facturas' n, coalesce((select sum(m - c) from (select max(number) - min(number) + 1 m, count(*) c from inv group by org_id, series, year) x), 0)::bigint real, 0::bigint esperado
  union all select 2, 'Números de factura repetidos', count(*), 0 from (select 1 from inv group by org_id, series, year, number having count(*) > 1) x
  union all select 3, 'Números de expediente repetidos', count(*), 0 from (select 1 from cases group by org_id, year, number having count(*) > 1) x
  union all select 4, 'Huecos en la numeración de expedientes de este año', coalesce(max(number) - min(number) + 1 - count(*), 0), 0 from cases where year = extract(year from now()) and org_id = (select org_id from k limit 1)
  union all select 5, 'Facturas emitidas sin su registro encadenado', count(*), 0 from inv i where i.series <> 'C' and i.issued_at > (select min(created_at) from cases where title like 'Asunto %') and not exists (select 1 from invoice_records r where r.invoice_id = i.id)
  union all select 6, 'Eslabones rotos en la cadena de facturas', count(*), 0 from (select prev_hash, lag(hash, 1, '') over (partition by org_id order by seq) before from invoice_records) x where prev_hash <> before
  union all select 7, 'Facturas cuyo pagado no es la suma de sus cobros', count(*), 0 from inv i where i.series <> 'C' and i.paid_amount <> coalesce((select sum(amount) from payments p where p.invoice_id = i.id), 0)
  union all select 8, 'Cobros contados dos veces', count(*), 0 from (select 1 from payments p join inv i on i.id = p.invoice_id join k on k.id = i.case_id group by i.id having count(*) > 1) x
  union all select 9, 'Facturas de asuntos con un total que no es 251,90 €', count(*), 0 from inv i join k on k.id = i.case_id where i.total <> 251.90
  union all select 10, 'Horas facturadas en dos facturas o sin factura existente', count(*), 0 from time_entries t join k on k.id = t.case_id where t.invoice_id is not null and not exists (select 1 from invoices i where i.id = t.invoice_id)
  union all select 11, 'Documentos sin versión', count(*), 0 from documents d join k on k.id = d.case_id where not exists (select 1 from document_versions v where v.document_id = d.id)
  union all select 12, 'Documentos de asuntos sin analizar por el antivirus', count(*), 0 from document_versions v join documents d on d.id = v.document_id join k on k.id = d.case_id where v.scan_status <> 'LIMPIO'
  union all select 13, 'Correos de asuntos en un estado sin resolver', count(*), 0 from messages m join communication_threads t on t.id = m.thread_id join k on k.id = t.case_id where m.status not in ('ENVIADO', 'BORRADOR', 'ERROR')
  union all select 14, 'Expedientes con cliente de otro despacho', count(*), 0 from cases c join clients x on x.id = c.client_id where x.org_id <> c.org_id
  union all select 15, 'Interbloqueos registrados', deadlocks, 0 from pg_stat_database where datname = current_database()
  union all select 16, 'Transacciones abiertas de más de un minuto', count(*), 0 from pg_stat_activity where datname = current_database() and xact_start < now() - interval '1 minute'
) x order by o;
