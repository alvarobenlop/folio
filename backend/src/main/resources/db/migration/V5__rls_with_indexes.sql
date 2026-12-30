-- =====================================================================
-- Aislamiento que aprovecha los índices.
-- «org_id = X or sistema» obligaba a recorrer la tabla entera: un OR con un parámetro no puede usar un índice que empieza por org_id.
-- «org_id = any(despachos visibles)» significa lo mismo y sí lo usa. Medido con 8.000 expedientes: listado de 168 ms a pocos milisegundos.
-- =====================================================================
create function app_orgs() returns uuid[] language sql stable parallel safe
  as $$ select case when app_system() then (select array_agg(id) from organizations) else array[app_org()] end $$;

do $$
declare t record;
begin
  -- Solo donde org_id es obligatorio: access_log y auth_tokens admiten filas sin despacho, que solo ve el sistema.
  for t in select c.table_name from information_schema.columns c join pg_policies p on p.schemaname = 'public' and p.tablename = c.table_name and p.policyname = 'despacho'
           where c.table_schema = 'public' and c.column_name = 'org_id' and c.is_nullable = 'NO' loop
    execute format('drop policy despacho on %I', t.table_name);
    execute format('create policy despacho on %I using (org_id = any((select app_orgs())::uuid[])) with check (org_id = (select app_org()) or (select app_system()))', t.table_name);
  end loop;
end $$;

grant execute on function app_orgs() to ${app_user};
