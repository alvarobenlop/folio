# Planes de ejecución

Obtenidos con `loadtest/Evidence.java` y `EXPLAIN (ANALYZE, BUFFERS)`, como `folio_app` y con RLS activa. Cada consulta se ejecuta cinco veces y se muestra la mediana. «Antes» repone la política de V2 dentro de una transacción que se deshace.

| Consulta | Antes, V2 (ms) | Ahora, V5 (ms) |
|---|---|---|
| Lista de expedientes, página 21 | 50,1 | 9,7 |
| Buscar expedientes por texto | 2,8 | 2,6 |
| Buscador general, clientes | 0,0 | 0,1 |
| Buscador general, tareas | 3,6 | 6,3 |
| Buscador general, documentos | 17,2 | 19,7 |
| Actividad reciente | 24,9 | 25,2 |
| Agenda del mes | 1,9 | 1,4 |
| Fragmentos de documentos por texto | 37,5 | 35,7 |

## Lista de expedientes, página 21

```sql
select c.id, c.reference, k.display_name, s.name, (select min(d.due_on) from deadlines d where d.case_id = c.id and d.deleted_at is null and d.status in ('PROPUESTO','CONFIRMADO')) next_deadline from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id where c.deleted_at is null and (c.responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = c.id and acl.user_id = :me)) order by c.year desc, c.number desc limit 25 offset 500
```

Antes:

```text
Limit (actual time=48.293..49.878 rows=25 loops=1)
  Buffers: shared hit=33189 read=41
  InitPlan 10
    ->  Result (actual time=0.003..0.004 rows=1 loops=1)
  InitPlan 11
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 12
    ->  Result (actual time=0.001..0.002 rows=1 loops=1)
  InitPlan 13
    ->  Result (never executed)
  InitPlan 14
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 15
    ->  Result (never executed)
  InitPlan 16
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  InitPlan 17
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  ->  Result (actual time=12.850..49.858 rows=525 loops=1)
        Buffers: shared hit=33189 read=41
        ->  Sort (actual time=12.509..12.548 rows=525 loops=1)
              Sort Key: c.year DESC, c.number DESC
              Sort Method: top-N heapsort  Memory: 187kB
              Buffers: shared hit=11697
              ->  Nested Loop (actual time=0.064..10.578 rows=3743 loops=1)
                    Buffers: shared hit=11694
                    ->  Nested Loop (actual time=0.053..5.879 rows=3743 loops=1)
                          Buffers: shared hit=465
                          ->  Hash Join (actual time=0.042..4.979 rows=3743 loops=1)
                                Hash Cond: (c.status_id = s.id)
                                Buffers: shared hit=443
                                ->  Seq Scan on cases c (actual time=0.021..4.376 rows=3743 loops=1)
                                      Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 10).col1) OR (InitPlan 11).col1) AND ((responsible_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR (ANY (id = (hashed Sub…
                                      Rows Removed by Filter: 4287
                                      Buffers: shared hit=442
                                      SubPlan 9
                                        ->  Seq Scan on case_lawyers acl (actual time=0.008..0.845 rows=1603 loops=1)
                                              Filter: (((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid))
                                              Rows Removed by Filter: 6407
                                              Buffers: shared hit=92
                                              InitPlan 7
                                                ->  Result (actual time=0.001..0.001 rows=1 loops=1)
                                              InitPlan 8
                                                ->  Result (actual time=0.000..0.000 rows=1 loops=1)
                                ->  Hash (actual time=0.015..0.015 rows=11 loops=1)
                                      Buckets: 1024  Batches: 1  Memory Usage: 9kB
                                      Buffers: shared hit=1
                                      ->  Seq Scan on case_statuses s (actual time=0.008..0.011 rows=11 loops=1)
                                            Filter: ((org_id = (InitPlan 16).col1) OR (InitPlan 17).col1)
                                            Rows Removed by Filter: 22
                                            Buffers: shared hit=1
                          ->  Memoize (actual time=0.000..0.000 rows=1 loops=3743)
                                Cache Key: c.area_id
                                Cache Mode: logical
                                Hits: 3732  Misses: 11  Evictions: 0  Overflows: 0  Memory Usage: 2kB
                                Buffers: shared hit=22
                                ->  Index Scan using practice_areas_pkey on practice_areas a (actual time=0.001..0.001 rows=1 loops=11)
                                      Index Cond: (id = c.area_id)
                                      Filter: ((org_id = (InitPlan 14).col1) OR (InitPlan 15).col1)
                                      Buffers: shared hit=22
                    ->  Index Scan using clients_pkey on clients k (actual time=0.001..0.001 rows=1 loops=3743)
                          Index Cond: (id = c.client_id)
                          Filter: ((org_id = (InitPlan 12).col1) OR (InitPlan 13).col1)
                          Buffers: shared hit=11229
        SubPlan 3
          ->  Aggregate (actual time=0.071..0.071 rows=1 loops=525)
                Buffers: shared hit=21492 read=41
                InitPlan 1
                  ->  Result (actual time=0.005..0.006 rows=1 loops=1)
                InitPlan 2
                  ->  Result (never executed)
                ->  Index Scan using ix_deadlines_case on deadlines d (actual time=0.070..0.071 rows=0 loops=525)
                      Index Cond: (case_id = c.id)
                      Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (status = ANY ('{PROPUESTO,CONFIRMADO}'::text[])))
                      Rows Removed by Filter: 0
                      Buffers: shared hit=21492 read=41
Planning:
  Buffers: shared hit=674
Planning Time: 3.558 ms
Execution Time: 50.134 ms
```

Ahora:

```text
Limit (actual time=9.417..9.448 rows=25 loops=1)
  Buffers: shared hit=2375
  InitPlan 7
    ->  Result (actual time=0.093..0.094 rows=1 loops=1)
  InitPlan 8
    ->  Result (actual time=0.098..0.098 rows=1 loops=1)
  InitPlan 9
    ->  Result (actual time=0.278..0.278 rows=1 loops=1)
          Buffers: shared hit=35
  InitPlan 10
    ->  Result (actual time=0.109..0.109 rows=1 loops=1)
  ->  Result (actual time=8.627..9.433 rows=525 loops=1)
        Buffers: shared hit=2375
        ->  Sort (actual time=8.495..8.514 rows=525 loops=1)
              Sort Key: c.year DESC, c.number DESC
              Sort Method: top-N heapsort  Memory: 160kB
              Buffers: shared hit=1317
              ->  Hash Join (actual time=2.355..6.473 rows=3743 loops=1)
                    Hash Cond: (c.area_id = a.id)
                    Buffers: shared hit=1317
                    ->  Nested Loop (actual time=2.060..5.557 rows=3743 loops=1)
                          Buffers: shared hit=1281
                          ->  Hash Join (actual time=1.937..4.453 rows=3743 loops=1)
                                Hash Cond: (c.client_id = k.id)
                                Buffers: shared hit=1269
                                ->  Index Scan using ix_cases_responsible on cases c (actual time=0.535..2.513 rows=3743 loops=1)
                                      Index Cond: (org_id = ANY ((InitPlan 7).col1))
                                      Filter: ((responsible_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR (ANY (id = (hashed SubPlan 6).col1)))
                                      Rows Removed by Filter: 4276
                                      Buffers: shared hit=1079
                                      SubPlan 6
                                        ->  Index Only Scan using ix_case_lawyers_user on case_lawyers acl (actual time=0.073..0.202 rows=1603 loops=1)
                                              Index Cond: ((org_id = ANY ((InitPlan 5).col1)) AND (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid))
                                              Heap Fetches: 0
                                              Buffers: shared hit=19
                                              InitPlan 5
                                                ->  Result (actual time=0.081..0.081 rows=1 loops=1)
                                ->  Hash (actual time=1.385..1.385 rows=5012 loops=1)
                                      Buckets: 8192  Batches: 1  Memory Usage: 395kB
                                      Buffers: shared hit=190
                                      ->  Seq Scan on clients k (actual time=0.103..0.852 rows=5012 loops=1)
                                            Filter: (org_id = ANY ((InitPlan 8).col1))
                                            Rows Removed by Filter: 8
                                            Buffers: shared hit=190
                          ->  Memoize (actual time=0.000..0.000 rows=1 loops=3743)
                                Cache Key: c.status_id
                                Cache Mode: logical
                                Hits: 3737  Misses: 6  Evictions: 0  Overflows: 0  Memory Usage: 1kB
                                Buffers: shared hit=12
                                ->  Index Scan using case_statuses_org_id_id_key on case_statuses s (actual time=0.002..0.002 rows=1 loops=6)
                                      Index Cond: ((org_id = ANY ((InitPlan 10).col1)) AND (id = c.status_id))
                                      Buffers: shared hit=12
                    ->  Hash (actual time=0.290..0.290 rows=11 loops=1)
                          Buckets: 1024  Batches: 1  Memory Usage: 9kB
                          Buffers: shared hit=36
                          ->  Seq Scan on practice_areas a (actual time=0.285..0.287 rows=11 loops=1)
                                Filter: (org_id = ANY ((InitPlan 9).col1))
                                Rows Removed by Filter: 22
                                Buffers: shared hit=36
        SubPlan 2
          ->  Aggregate (actual time=0.002..0.002 rows=1 loops=525)
                Buffers: shared hit=1058
                InitPlan 1
                  ->  Result (actual time=0.116..0.116 rows=1 loops=1)
                ->  Index Scan using ix_deadlines_case on deadlines d (actual time=0.001..0.001 rows=0 loops=525)
                      Index Cond: ((org_id = ANY ((InitPlan 1).col1)) AND (case_id = c.id))
                      Filter: ((deleted_at IS NULL) AND (status = ANY ('{PROPUESTO,CONFIRMADO}'::text[])))
                      Rows Removed by Filter: 0
                      Buffers: shared hit=1058
Planning:
  Buffers: shared hit=107
Planning Time: 1.387 ms
Execution Time: 9.654 ms
```

## Buscar expedientes por texto

```sql
select c.id, c.title from cases c where c.deleted_at is null and c.search like '%garcia%' and (c.responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = c.id and acl.user_id = :me)) limit 5
```

Antes:

```text
Limit (actual time=2.768..2.769 rows=0 loops=1)
  Buffers: shared hit=350
  InitPlan 7
    ->  Result (actual time=0.003..0.003 rows=1 loops=1)
  InitPlan 8
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  ->  Seq Scan on cases c (actual time=2.767..2.768 rows=0 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND (search ~~ '%garcia%'::text) AND ((responsible_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR EXISTS(SubPlan 3)))
        Rows Removed by Filter: 8030
        Buffers: shared hit=350
        SubPlan 3
          ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                Index Cond: ((case_id = c.id) AND (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid))
                Filter: ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1)
                InitPlan 1
                  ->  Result (never executed)
                InitPlan 2
                  ->  Result (never executed)
Planning Time: 0.174 ms
Execution Time: 2.786 ms
```

Ahora:

```text
Limit (actual time=2.611..2.611 rows=0 loops=1)
  Buffers: shared hit=1060
  InitPlan 5
    ->  Result (actual time=0.101..0.101 rows=1 loops=1)
  ->  Index Scan using ix_cases_responsible on cases c (actual time=2.610..2.610 rows=0 loops=1)
        Index Cond: (org_id = ANY ((InitPlan 5).col1))
        Filter: ((search ~~ '%garcia%'::text) AND ((responsible_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR EXISTS(SubPlan 2)))
        Rows Removed by Filter: 8019
        Buffers: shared hit=1060
        SubPlan 2
          ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                Index Cond: ((case_id = c.id) AND (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid))
                Filter: (org_id = ANY ((InitPlan 1).col1))
                InitPlan 1
                  ->  Result (never executed)
Planning:
  Buffers: shared hit=8
Planning Time: 0.314 ms
Execution Time: 2.623 ms
```

## Buscador general, clientes

```sql
select c.id, c.display_name from clients c where c.deleted_at is null and c.search like '%garcia%' limit 5
```

Antes:

```text
Limit (actual time=0.015..0.017 rows=5 loops=1)
  Buffers: shared hit=3
  InitPlan 1
    ->  Result (actual time=0.003..0.003 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  ->  Seq Scan on clients c (actual time=0.014..0.016 rows=5 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (search ~~ '%garcia%'::text))
        Rows Removed by Filter: 20
        Buffers: shared hit=3
Planning Time: 0.076 ms
Execution Time: 0.025 ms
```

Ahora:

```text
Limit (actual time=0.102..0.105 rows=5 loops=1)
  Buffers: shared hit=3
  InitPlan 1
    ->  Result (actual time=0.091..0.091 rows=1 loops=1)
  ->  Seq Scan on clients c (actual time=0.102..0.104 rows=5 loops=1)
        Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 1).col1)) AND (search ~~ '%garcia%'::text))
        Rows Removed by Filter: 20
        Buffers: shared hit=3
Planning Time: 0.065 ms
Execution Time: 0.112 ms
```

## Buscador general, tareas

```sql
select t.id, t.title from tasks t where t.deleted_at is null and t.search like '%valdemar%' and (t.assignee_id = :me or t.created_by = :me or exists (select 1 from cases c where c.id = t.case_id and (c.responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = c.id and acl.user_id = :me)))) limit 5
```

Antes:

```text
Limit (actual time=3.615..3.618 rows=0 loops=1)
  Buffers: shared hit=553
  InitPlan 19
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  InitPlan 20
    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
  ->  Seq Scan on tasks t (actual time=3.615..3.616 rows=0 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 19).col1) OR (InitPlan 20).col1) AND (search ~~ '%valdemar%'::text) AND ((assignee_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR (created_by = 'd1681…
        Rows Removed by Filter: 24021
        Buffers: shared hit=553
        SubPlan 9
          ->  Index Scan using cases_pkey on cases c (never executed)
                Index Cond: (id = t.case_id)
                Filter: (((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND ((responsible_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR EXISTS(SubPlan 3)))
                InitPlan 7
                  ->  Result (never executed)
                InitPlan 8
                  ->  Result (never executed)
                SubPlan 3
                  ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                        Index Cond: ((case_id = c.id) AND (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid))
                        Filter: ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1)
                        InitPlan 1
                          ->  Result (never executed)
                        InitPlan 2
                          ->  Result (never executed)
Planning Time: 0.279 ms
Execution Time: 3.645 ms
```

Ahora:

```text
Limit (actual time=6.265..6.266 rows=0 loops=1)
  Buffers: shared hit=24044
  InitPlan 13
    ->  Result (actual time=0.668..0.669 rows=1 loops=1)
  ->  Index Scan using ix_tasks_due on tasks t (actual time=6.265..6.265 rows=0 loops=1)
        Index Cond: (org_id = ANY ((InitPlan 13).col1))
        Filter: ((search ~~ '%valdemar%'::text) AND ((assignee_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR (created_by = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR EXISTS(SubPlan 6)))
        Rows Removed by Filter: 24016
        Buffers: shared hit=24044
        SubPlan 6
          ->  Index Scan using cases_pkey on cases c (never executed)
                Index Cond: (id = t.case_id)
                Filter: ((org_id = ANY ((InitPlan 5).col1)) AND ((responsible_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) OR EXISTS(SubPlan 2)))
                InitPlan 5
                  ->  Result (never executed)
                SubPlan 2
                  ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                        Index Cond: ((case_id = c.id) AND (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid))
                        Filter: (org_id = ANY ((InitPlan 1).col1))
                        InitPlan 1
                          ->  Result (never executed)
Planning Time: 0.352 ms
Execution Time: 6.292 ms
```

## Buscador general, documentos

```sql
select d.id, d.name from documents d where d.deleted_at is null and (f_norm(d.name) like '%garcia%' or exists (select 1 from document_chunks ch where ch.document_id = d.id and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', 'garcia'))) limit 5
```

Antes:

```text
Limit (actual time=17.172..17.174 rows=0 loops=1)
  Buffers: shared hit=901 read=4205
  InitPlan 7
    ->  Result (actual time=0.003..0.003 rows=1 loops=1)
  InitPlan 8
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  ->  Seq Scan on documents d (actual time=17.171..17.172 rows=0 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND ((f_norm(name) ~~ '%garcia%'::text) OR (ANY (id = (hashed SubPlan 6).col1))))
        Rows Removed by Filter: 4021
        Buffers: shared hit=901 read=4205
        SubPlan 6
          ->  Seq Scan on document_chunks ch (actual time=11.825..11.826 rows=0 loops=1)
                Filter: (((org_id = (InitPlan 4).col1) OR (InitPlan 5).col1) AND (tsv @@ '''garci'''::tsquery))
                Rows Removed by Filter: 20021
                Buffers: shared hit=800 read=4205
                InitPlan 4
                  ->  Result (actual time=0.002..0.002 rows=1 loops=1)
                InitPlan 5
                  ->  Result (actual time=0.000..0.001 rows=1 loops=1)
Planning Time: 0.219 ms
Execution Time: 17.195 ms
```

Ahora:

```text
Limit (actual time=19.673..19.675 rows=0 loops=1)
  Buffers: shared hit=1003 read=4109
  InitPlan 5
    ->  Result (actual time=0.118..0.118 rows=1 loops=1)
  ->  Index Scan using ix_documents_client on documents d (actual time=19.323..19.325 rows=0 loops=1)
        Index Cond: (org_id = ANY ((InitPlan 5).col1))
        Filter: ((f_norm(name) ~~ '%garcia%'::text) OR (ANY (id = (hashed SubPlan 4).col1)))
        Rows Removed by Filter: 4017
        Buffers: shared hit=1003 read=4109
        SubPlan 4
          ->  Seq Scan on document_chunks ch (actual time=12.926..12.927 rows=0 loops=1)
                Filter: ((org_id = ANY ((InitPlan 3).col1)) AND (tsv @@ '''garci'''::tsquery))
                Rows Removed by Filter: 20021
                Buffers: shared hit=896 read=4109
                InitPlan 3
                  ->  Result (actual time=0.088..0.088 rows=1 loops=1)
Planning:
  Buffers: shared hit=8
Planning Time: 0.826 ms
Execution Time: 19.699 ms
```

## Actividad reciente

```sql
select x.id, k.reference, x.title, u.full_name from case_activities x join cases k on k.id = x.case_id left join users u on u.id = x.user_id where x.deleted_at is null and k.deleted_at is null order by x.created_at desc limit 8
```

Antes:

```text
Limit (actual time=24.807..24.812 rows=8 loops=1)
  Buffers: shared hit=2407
  InitPlan 1
    ->  Result (actual time=0.003..0.004 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  InitPlan 3
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 5
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 6
    ->  Result (actual time=0.001..0.002 rows=1 loops=1)
  ->  Sort (actual time=24.807..24.809 rows=8 loops=1)
        Sort Key: x.created_at DESC
        Sort Method: top-N heapsort  Memory: 27kB
        Buffers: shared hit=2407
        ->  Hash Left Join (actual time=1.769..19.730 rows=48664 loops=1)
              Hash Cond: (x.user_id = u.id)
              Buffers: shared hit=2407
              ->  Hash Join (actual time=1.745..13.918 rows=48664 loops=1)
                    Hash Cond: (x.case_id = k.id)
                    Buffers: shared hit=2405
                    ->  Seq Scan on case_activities x (actual time=0.011..5.768 rows=48664 loops=1)
                          Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1))
                          Rows Removed by Filter: 9
                          Buffers: shared hit=2055
                    ->  Hash (actual time=1.716..1.717 rows=8019 loops=1)
                          Buckets: 8192  Batches: 1  Memory Usage: 526kB
                          Buffers: shared hit=350
                          ->  Seq Scan on cases k (actual time=0.006..1.179 rows=8019 loops=1)
                                Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 3).col1) OR (InitPlan 4).col1))
                                Rows Removed by Filter: 11
                                Buffers: shared hit=350
              ->  Hash (actual time=0.022..0.023 rows=7 loops=1)
                    Buckets: 1024  Batches: 1  Memory Usage: 9kB
                    Buffers: shared hit=2
                    ->  Seq Scan on users u (actual time=0.018..0.021 rows=7 loops=1)
                          Filter: ((InitPlan 5).col1 OR (id = (InitPlan 6).col1) OR (ANY (id = (hashed SubPlan 12).col1)))
                          Rows Removed by Filter: 3
                          Buffers: shared hit=2
                          SubPlan 12
                            ->  Seq Scan on memberships m (actual time=0.005..0.007 rows=7 loops=1)
                                  Filter: ((org_id = (InitPlan 10).col1) OR (InitPlan 11).col1)
                                  Rows Removed by Filter: 4
                                  Buffers: shared hit=1
                                  InitPlan 10
                                    ->  Result (actual time=0.001..0.002 rows=1 loops=1)
                                  InitPlan 11
                                    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
Planning:
  Buffers: shared hit=10
Planning Time: 0.336 ms
Execution Time: 24.894 ms
```

Ahora:

```text
Limit (actual time=25.053..25.057 rows=8 loops=1)
  Buffers: shared hit=2407
  InitPlan 1
    ->  Result (actual time=0.098..0.098 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.068..0.068 rows=1 loops=1)
  InitPlan 3
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  ->  Sort (actual time=25.052..25.054 rows=8 loops=1)
        Sort Key: x.created_at DESC
        Sort Method: top-N heapsort  Memory: 27kB
        Buffers: shared hit=2407
        ->  Hash Left Join (actual time=2.663..20.909 rows=48664 loops=1)
              Hash Cond: (x.user_id = u.id)
              Buffers: shared hit=2407
              ->  Hash Join (actual time=2.369..15.965 rows=48664 loops=1)
                    Hash Cond: (x.case_id = k.id)
                    Buffers: shared hit=2405
                    ->  Seq Scan on case_activities x (actual time=0.108..7.602 rows=48664 loops=1)
                          Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 1).col1)))
                          Rows Removed by Filter: 9
                          Buffers: shared hit=2055
                    ->  Hash (actual time=2.243..2.243 rows=8019 loops=1)
                          Buckets: 8192  Batches: 1  Memory Usage: 526kB
                          Buffers: shared hit=350
                          ->  Seq Scan on cases k (actual time=0.074..1.661 rows=8019 loops=1)
                                Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 2).col1)))
                                Rows Removed by Filter: 11
                                Buffers: shared hit=350
              ->  Hash (actual time=0.293..0.293 rows=7 loops=1)
                    Buckets: 1024  Batches: 1  Memory Usage: 9kB
                    Buffers: shared hit=2
                    ->  Seq Scan on users u (actual time=0.289..0.291 rows=7 loops=1)
                          Filter: ((InitPlan 3).col1 OR (id = (InitPlan 4).col1) OR (ANY (id = (hashed SubPlan 8).col1)))
                          Rows Removed by Filter: 3
                          Buffers: shared hit=2
                          SubPlan 8
                            ->  Seq Scan on memberships m (actual time=0.274..0.276 rows=7 loops=1)
                                  Filter: (org_id = ANY ((InitPlan 7).col1))
                                  Rows Removed by Filter: 4
                                  Buffers: shared hit=1
                                  InitPlan 7
                                    ->  Result (actual time=0.270..0.270 rows=1 loops=1)
Planning:
  Buffers: shared hit=10
Planning Time: 1.182 ms
Execution Time: 25.155 ms
```

## Agenda del mes

```sql
select x.id, x.title, k.reference from appointments x left join cases k on k.id = x.case_id where x.deleted_at is null and x.starts_at >= now() - interval '15 days' and x.starts_at < now() + interval '15 days' and x.user_id = :me
```

Antes:

```text
Hash Right Join (actual time=0.920..1.855 rows=147 loops=1)
  Hash Cond: (k.id = x.case_id)
  Buffers: shared hit=457
  InitPlan 1
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  InitPlan 2
    ->  Result (never executed)
  InitPlan 3
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  ->  Seq Scan on cases k (actual time=0.006..0.620 rows=8019 loops=1)
        Filter: ((org_id = (InitPlan 3).col1) OR (InitPlan 4).col1)
        Rows Removed by Filter: 11
        Buffers: shared hit=350
  ->  Hash (actual time=0.913..0.913 rows=147 loops=1)
        Buckets: 1024  Batches: 1  Memory Usage: 19kB
        Buffers: shared hit=107
        ->  Seq Scan on appointments x (actual time=0.008..0.902 rows=147 loops=1)
              Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid) AND (starts_at >= (now() - '15 days'::interval)) AND (start…
              Rows Removed by Filter: 4861
              Buffers: shared hit=107
Planning:
  Buffers: shared hit=6
Planning Time: 0.155 ms
Execution Time: 1.872 ms
```

Ahora:

```text
Hash Right Join (actual time=0.256..1.427 rows=147 loops=1)
  Hash Cond: (k.id = x.case_id)
  Buffers: shared hit=372
  InitPlan 1
    ->  Result (actual time=0.087..0.087 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.075..0.075 rows=1 loops=1)
  ->  Seq Scan on cases k (actual time=0.079..0.936 rows=8019 loops=1)
        Filter: (org_id = ANY ((InitPlan 2).col1))
        Rows Removed by Filter: 11
        Buffers: shared hit=350
  ->  Hash (actual time=0.176..0.176 rows=147 loops=1)
        Buckets: 1024  Batches: 1  Memory Usage: 19kB
        Buffers: shared hit=22
        ->  Bitmap Heap Scan on appointments x (actual time=0.116..0.163 rows=147 loops=1)
              Recheck Cond: ((org_id = ANY ((InitPlan 1).col1)) AND (starts_at >= (now() - '15 days'::interval)) AND (starts_at < (now() + '15 days'::interval)) AND (deleted_at IS NULL))
              Filter: (user_id = 'd1681bce-7631-4f74-b801-2306d02f87f6'::uuid)
              Rows Removed by Filter: 581
              Heap Blocks: exact=17
              Buffers: shared hit=22
              ->  Bitmap Index Scan on ix_appointments (actual time=0.111..0.111 rows=728 loops=1)
                    Index Cond: ((org_id = ANY ((InitPlan 1).col1)) AND (starts_at >= (now() - '15 days'::interval)) AND (starts_at < (now() + '15 days'::interval)))
                    Buffers: shared hit=5
Planning:
  Buffers: shared hit=6
Planning Time: 0.136 ms
Execution Time: 1.445 ms
```

## Fragmentos de documentos por texto

```sql
select ch.id, d.name from document_chunks ch join documents d on d.id = ch.document_id where d.deleted_at is null and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', 'penalización or 612') order by ts_rank_cd(ch.tsv, websearch_to_tsquery('public.es_unaccent', 'penalización or 612')) desc limit 60
```

Antes:

```text
Limit (actual time=37.402..37.409 rows=60 loops=1)
  Buffers: shared hit=1160 read=3949
  InitPlan 1
    ->  Result (actual time=0.002..0.003 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  InitPlan 3
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
  ->  Sort (actual time=37.401..37.404 rows=60 loops=1)
        Sort Key: (ts_rank_cd(ch.tsv, '''penalizacion'' | ''612'''::tsquery)) DESC
        Sort Method: top-N heapsort  Memory: 29kB
        Buffers: shared hit=1160 read=3949
        ->  Hash Join (actual time=0.866..34.497 rows=20001 loops=1)
              Hash Cond: (ch.document_id = d.id)
              Buffers: shared hit=1157 read=3949
              ->  Seq Scan on document_chunks ch (actual time=0.053..9.946 rows=20001 loops=1)
                    Filter: (((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (tsv @@ '''penalizacion'' | ''612'''::tsquery))
                    Rows Removed by Filter: 20
                    Buffers: shared hit=1056 read=3949
              ->  Hash (actual time=0.779..0.779 rows=4017 loops=1)
                    Buckets: 4096  Batches: 1  Memory Usage: 275kB
                    Buffers: shared hit=101
                    ->  Seq Scan on documents d (actual time=0.005..0.523 rows=4017 loops=1)
                          Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 3).col1) OR (InitPlan 4).col1))
                          Rows Removed by Filter: 4
                          Buffers: shared hit=101
Planning:
  Buffers: shared hit=42
Planning Time: 0.740 ms
Execution Time: 37.483 ms
```

Ahora:

```text
Limit (actual time=35.627..35.633 rows=60 loops=1)
  Buffers: shared hit=1317 read=3789
  InitPlan 1
    ->  Result (actual time=0.114..0.114 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.082..0.082 rows=1 loops=1)
  ->  Sort (actual time=35.627..35.629 rows=60 loops=1)
        Sort Key: (ts_rank_cd(ch.tsv, '''penalizacion'' | ''612'''::tsquery)) DESC
        Sort Method: top-N heapsort  Memory: 29kB
        Buffers: shared hit=1317 read=3789
        ->  Hash Join (actual time=1.370..33.513 rows=20001 loops=1)
              Hash Cond: (ch.document_id = d.id)
              Buffers: shared hit=1317 read=3789
              ->  Seq Scan on document_chunks ch (actual time=0.167..9.907 rows=20001 loops=1)
                    Filter: ((org_id = ANY ((InitPlan 1).col1)) AND (tsv @@ '''penalizacion'' | ''612'''::tsquery))
                    Rows Removed by Filter: 20
                    Buffers: shared hit=1216 read=3789
              ->  Hash (actual time=1.167..1.168 rows=4017 loops=1)
                    Buckets: 4096  Batches: 1  Memory Usage: 275kB
                    Buffers: shared hit=101
                    ->  Seq Scan on documents d (actual time=0.086..0.665 rows=4017 loops=1)
                          Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 2).col1)))
                          Rows Removed by Filter: 4
                          Buffers: shared hit=101
Planning:
  Buffers: shared hit=24
Planning Time: 0.836 ms
Execution Time: 35.699 ms
```
