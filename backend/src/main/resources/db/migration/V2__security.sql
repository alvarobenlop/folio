-- =====================================================================
-- Aislamiento multidespacho (RLS), inmutabilidad y privilegios.
-- La aplicación se conecta con el rol restringido ${app_user}; Flyway con el propietario.
-- =====================================================================
do $$
declare t record;
begin
  for t in select c.table_name, c.is_nullable from information_schema.columns c join information_schema.tables b using (table_schema, table_name)
           where c.table_schema = 'public' and c.column_name = 'org_id' and b.table_type = 'BASE TABLE' loop
    execute format('alter table %I enable row level security', t.table_name);
    if t.table_name in ('holiday_calendars','holidays','deadline_rules') then
      -- Datos oficiales (org_id nulo): legibles por todos, no modificables por un despacho.
      execute format('create policy leer on %I for select using (org_id is null or org_id = (select app_org()) or (select app_system()))', t.table_name);
      execute format('create policy crear on %I for insert with check (org_id = (select app_org()))', t.table_name);
      execute format('create policy editar on %I for update using (org_id = (select app_org()))', t.table_name);
      execute format('create policy borrar on %I for delete using (org_id = (select app_org()))', t.table_name);
    else
      execute format('create policy despacho on %I using (org_id = (select app_org()) or (select app_system())) with check (org_id = (select app_org()) or (select app_system()))', t.table_name);
    end if;
  end loop;
end $$;

alter table organizations enable row level security;
create policy despacho on organizations using (id = (select app_org()) or (select app_system())) with check (id = (select app_org()) or (select app_system()));

-- Identidades globales: visibles si pertenecen al despacho activo; modificables solo por su titular o el sistema.
alter table users enable row level security;
create policy ver on users for select using ((select app_system()) or id = (select app_user()) or exists (select 1 from memberships m where m.user_id = users.id));
create policy crear on users for insert with check ((select app_system()));
create policy editar on users for update using ((select app_system()) or id = (select app_user()));

-- ---------- Inmutabilidad ----------
create function deny_change() returns trigger language plpgsql as $$
begin raise exception 'Registro inalterable: % sobre % no está permitido', tg_op, tg_table_name using errcode = 'P0001'; end $$;
create trigger audit_append_only before update or delete on audit_log for each row execute function deny_change();
create trigger access_append_only before update or delete on access_log for each row execute function deny_change();
create trigger records_append_only before update or delete on invoice_records for each row execute function deny_change();

create function guard_invoice() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' then
    if old.status <> 'BORRADOR' then raise exception 'Una factura emitida no puede eliminarse' using errcode = 'P0001'; end if;
    return old;
  end if;
  if old.status <> 'BORRADOR' and
     (new.series, new.year, new.number, new.full_number, new.type, new.client_id, new.case_id, new.issue_date, new.customer_name, new.customer_tax_id, new.customer_address,
      new.issuer_name, new.issuer_tax_id, new.issuer_address, new.irpf_rate, new.subtotal, new.vat_amount, new.irpf_amount, new.disbursements, new.total, new.issued_at, new.rectifies_id, new.rectification_reason)
     is distinct from
     (old.series, old.year, old.number, old.full_number, old.type, old.client_id, old.case_id, old.issue_date, old.customer_name, old.customer_tax_id, old.customer_address,
      old.issuer_name, old.issuer_tax_id, old.issuer_address, old.irpf_rate, old.subtotal, old.vat_amount, old.irpf_amount, old.disbursements, old.total, old.issued_at, old.rectifies_id, old.rectification_reason)
  then raise exception 'Una factura emitida no puede modificarse: emita una rectificativa' using errcode = 'P0001'; end if;
  if old.status <> 'BORRADOR' and new.status = 'BORRADOR' then raise exception 'Una factura emitida no puede volver a borrador' using errcode = 'P0001'; end if;
  return new;
end $$;
create trigger invoice_guard before update or delete on invoices for each row execute function guard_invoice();

create function guard_invoice_line() returns trigger language plpgsql as $$
declare st text;
begin
  select status into st from invoices where id = coalesce(new.invoice_id, old.invoice_id);
  if st is not null and st <> 'BORRADOR' then raise exception 'Las líneas de una factura emitida no pueden modificarse' using errcode = 'P0001'; end if;
  return coalesce(new, old);
end $$;
create trigger invoice_line_guard before insert or update or delete on invoice_lines for each row execute function guard_invoice_line();

-- ---------- Privilegios mínimos del rol de aplicación ----------
grant usage on schema public to ${app_user};
grant select, insert, update, delete on all tables in schema public to ${app_user};
grant usage, select on all sequences in schema public to ${app_user};
grant execute on all functions in schema public to ${app_user};
revoke update, delete, truncate on audit_log, access_log, invoice_records from ${app_user};
revoke delete on organizations, users, payments, retainer_movements from ${app_user};
revoke insert, update, delete on tax_settings from ${app_user};
revoke all on flyway_schema_history from ${app_user};
