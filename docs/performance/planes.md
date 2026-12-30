# Planes de ejecución

Obtenidos con `loadtest/Evidence.java` y `EXPLAIN (ANALYZE, BUFFERS)`, como `folio_app` y con RLS activa. Cada consulta se ejecuta cinco veces y se muestra la mediana. «Antes» repone la política de V2 dentro de una transacción que se deshace.

| Consulta | Antes, V2 (ms) | Ahora, V5 (ms) |
|---|---|---|
| Lista de expedientes, página 21 | 42,4 | 7,6 |
| Buscar expedientes por texto | 1,7 | 1,8 |
| Buscador general, clientes | 0,0 | 0,1 |
| Buscador general, tareas | 2,3 | 4,9 |
| Buscador general, documentos | 10,1 | 8,6 |
| Actividad reciente | 19,5 | 21,1 |
| Agenda del mes | 1,6 | 1,1 |
| Fragmentos de documentos por texto | 30,4 | 31,1 |

## Lista de expedientes, página 21

```sql
select c.id, c.reference, k.display_name, s.name, (select min(d.due_on) from deadlines d where d.case_id = c.id and d.deleted_at is null and d.status in ('PROPUESTO','CONFIRMADO')) next_deadline from cases c join clients k on k.id = c.client_id join practice_areas a on a.id = c.area_id join case_statuses s on s.id = c.status_id where c.deleted_at is null and (c.responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = c.id and acl.user_id = :me)) order by c.year desc, c.number desc limit 25 offset 500
```

Antes:

```text
Limit (actual time=40.856..42.312 rows=25 loops=1)
  Buffers: shared hit=35852
  InitPlan 10
    ->  Result (actual time=0.003..0.003 rows=1 loops=1)
  InitPlan 11
    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
  InitPlan 12
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 13
    ->  Result (never executed)
  InitPlan 14
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 15
    ->  Result (never executed)
  InitPlan 16
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 17
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  ->  Result (actual time=8.912..42.297 rows=525 loops=1)
        Buffers: shared hit=35852
        ->  Sort (actual time=8.836..8.858 rows=525 loops=1)
              Sort Key: c.year DESC, c.number DESC
              Sort Method: top-N heapsort  Memory: 187kB
              Buffers: shared hit=11694
              ->  Nested Loop (actual time=0.042..7.103 rows=3743 loops=1)
                    Buffers: shared hit=11694
                    ->  Nested Loop (actual time=0.037..3.926 rows=3743 loops=1)
                          Buffers: shared hit=465
                          ->  Hash Join (actual time=0.030..3.045 rows=3743 loops=1)
                                Hash Cond: (c.status_id = s.id)
                                Buffers: shared hit=443
                                ->  Seq Scan on cases c (actual time=0.011..2.481 rows=3743 loops=1)
                                      Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 10).col1) OR (InitPlan 11).col1) AND ((responsible_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR (ANY (id = (hashed Sub…
                                      Rows Removed by Filter: 4287
                                      Buffers: shared hit=442
                                      SubPlan 9
                                        ->  Seq Scan on case_lawyers acl (actual time=0.005..0.456 rows=1603 loops=1)
                                              Filter: (((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid))
                                              Rows Removed by Filter: 6407
                                              Buffers: shared hit=92
                                              InitPlan 7
                                                ->  Result (actual time=0.001..0.001 rows=1 loops=1)
                                              InitPlan 8
                                                ->  Result (actual time=0.000..0.000 rows=1 loops=1)
                                ->  Hash (actual time=0.010..0.011 rows=11 loops=1)
                                      Buckets: 1024  Batches: 1  Memory Usage: 9kB
                                      Buffers: shared hit=1
                                      ->  Seq Scan on case_statuses s (actual time=0.005..0.008 rows=11 loops=1)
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
          ->  Aggregate (actual time=0.063..0.063 rows=1 loops=525)
                Buffers: shared hit=24158
                InitPlan 1
                  ->  Result (actual time=0.003..0.003 rows=1 loops=1)
                InitPlan 2
                  ->  Result (never executed)
                ->  Index Scan using ix_deadlines_case on deadlines d (actual time=0.063..0.063 rows=0 loops=525)
                      Index Cond: (case_id = c.id)
                      Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (status = ANY ('{PROPUESTO,CONFIRMADO}'::text[])))
                      Rows Removed by Filter: 0
                      Buffers: shared hit=24158
Planning:
  Buffers: shared hit=12
Planning Time: 0.661 ms
Execution Time: 42.404 ms
```

Ahora:

```text
Limit (actual time=7.442..7.470 rows=25 loops=1)
  Buffers: shared hit=2339
  InitPlan 7
    ->  Result (actual time=0.091..0.091 rows=1 loops=1)
  InitPlan 8
    ->  Result (actual time=0.090..0.090 rows=1 loops=1)
  InitPlan 9
    ->  Result (actual time=0.114..0.114 rows=1 loops=1)
  InitPlan 10
    ->  Result (actual time=0.156..0.156 rows=1 loops=1)
  ->  Result (actual time=6.877..7.456 rows=525 loops=1)
        Buffers: shared hit=2339
        ->  Sort (actual time=6.782..6.801 rows=525 loops=1)
              Sort Key: c.year DESC, c.number DESC
              Sort Method: top-N heapsort  Memory: 188kB
              Buffers: shared hit=1281
              ->  Hash Join (actual time=1.616..5.196 rows=3743 loops=1)
                    Hash Cond: (c.area_id = a.id)
                    Buffers: shared hit=1281
                    ->  Nested Loop (actual time=1.486..4.616 rows=3743 loops=1)
                          Buffers: shared hit=1280
                          ->  Hash Join (actual time=1.314..3.608 rows=3743 loops=1)
                                Hash Cond: (c.client_id = k.id)
                                Buffers: shared hit=1268
                                ->  Index Scan using ix_cases_responsible on cases c (actual time=0.102..1.843 rows=3743 loops=1)
                                      Index Cond: (org_id = ANY ((InitPlan 7).col1))
                                      Filter: ((responsible_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR (ANY (id = (hashed SubPlan 6).col1)))
                                      Rows Removed by Filter: 4276
                                      Buffers: shared hit=1078
                                      SubPlan 6
                                        ->  Index Only Scan using ix_case_lawyers_user on case_lawyers acl (actual time=0.008..0.095 rows=1603 loops=1)
                                              Index Cond: ((org_id = ANY ((InitPlan 5).col1)) AND (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid))
                                              Heap Fetches: 0
                                              Buffers: shared hit=18
                                              InitPlan 5
                                                ->  Result (actual time=0.099..0.099 rows=1 loops=1)
                                ->  Hash (actual time=1.193..1.194 rows=5012 loops=1)
                                      Buckets: 8192  Batches: 1  Memory Usage: 395kB
                                      Buffers: shared hit=190
                                      ->  Seq Scan on clients k (actual time=0.095..0.734 rows=5012 loops=1)
                                            Filter: (org_id = ANY ((InitPlan 8).col1))
                                            Rows Removed by Filter: 8
                                            Buffers: shared hit=190
                          ->  Memoize (actual time=0.000..0.000 rows=1 loops=3743)
                                Cache Key: c.status_id
                                Cache Mode: logical
                                Hits: 3737  Misses: 6  Evictions: 0  Overflows: 0  Memory Usage: 1kB
                                Buffers: shared hit=12
                                ->  Index Scan using case_statuses_org_id_id_key on case_statuses s (actual time=0.003..0.003 rows=1 loops=6)
                                      Index Cond: ((org_id = ANY ((InitPlan 10).col1)) AND (id = c.status_id))
                                      Buffers: shared hit=12
                    ->  Hash (actual time=0.127..0.127 rows=11 loops=1)
                          Buckets: 1024  Batches: 1  Memory Usage: 9kB
                          Buffers: shared hit=1
                          ->  Seq Scan on practice_areas a (actual time=0.122..0.124 rows=11 loops=1)
                                Filter: (org_id = ANY ((InitPlan 9).col1))
                                Rows Removed by Filter: 22
                                Buffers: shared hit=1
        SubPlan 2
          ->  Aggregate (actual time=0.001..0.001 rows=1 loops=525)
                Buffers: shared hit=1058
                InitPlan 1
                  ->  Result (actual time=0.084..0.085 rows=1 loops=1)
                ->  Index Scan using ix_deadlines_case on deadlines d (actual time=0.001..0.001 rows=0 loops=525)
                      Index Cond: ((org_id = ANY ((InitPlan 1).col1)) AND (case_id = c.id))
                      Filter: ((deleted_at IS NULL) AND (status = ANY ('{PROPUESTO,CONFIRMADO}'::text[])))
                      Rows Removed by Filter: 0
                      Buffers: shared hit=1058
Planning:
  Buffers: shared hit=12
Planning Time: 0.609 ms
Execution Time: 7.591 ms
```

## Buscar expedientes por texto

```sql
select c.id, c.title from cases c where c.deleted_at is null and c.search like '%garcia%' and (c.responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = c.id and acl.user_id = :me)) limit 5
```

Antes:

```text
Limit (actual time=1.635..1.636 rows=0 loops=1)
  Buffers: shared hit=350
  InitPlan 7
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  InitPlan 8
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  ->  Seq Scan on cases c (actual time=1.635..1.635 rows=0 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND (search ~~ '%garcia%'::text) AND ((responsible_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR EXISTS(SubPlan 3)))
        Rows Removed by Filter: 8030
        Buffers: shared hit=350
        SubPlan 3
          ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                Index Cond: ((case_id = c.id) AND (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid))
                Filter: ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1)
                InitPlan 1
                  ->  Result (never executed)
                InitPlan 2
                  ->  Result (never executed)
Planning Time: 0.145 ms
Execution Time: 1.650 ms
```

Ahora:

```text
Limit (actual time=1.746..1.747 rows=0 loops=1)
  Buffers: shared hit=1060
  InitPlan 5
    ->  Result (actual time=0.084..0.084 rows=1 loops=1)
  ->  Index Scan using ix_cases_responsible on cases c (actual time=1.746..1.746 rows=0 loops=1)
        Index Cond: (org_id = ANY ((InitPlan 5).col1))
        Filter: ((search ~~ '%garcia%'::text) AND ((responsible_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR EXISTS(SubPlan 2)))
        Rows Removed by Filter: 8019
        Buffers: shared hit=1060
        SubPlan 2
          ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                Index Cond: ((case_id = c.id) AND (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid))
                Filter: (org_id = ANY ((InitPlan 1).col1))
                InitPlan 1
                  ->  Result (never executed)
Planning Time: 0.153 ms
Execution Time: 1.759 ms
```

## Buscador general, clientes

```sql
select c.id, c.display_name from clients c where c.deleted_at is null and c.search like '%garcia%' limit 5
```

Antes:

```text
Limit (actual time=0.012..0.014 rows=5 loops=1)
  Buffers: shared hit=3
  InitPlan 1
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
  ->  Seq Scan on clients c (actual time=0.012..0.013 rows=5 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (search ~~ '%garcia%'::text))
        Rows Removed by Filter: 20
        Buffers: shared hit=3
Planning Time: 0.063 ms
Execution Time: 0.021 ms
```

Ahora:

```text
Limit (actual time=0.087..0.089 rows=5 loops=1)
  Buffers: shared hit=3
  InitPlan 1
    ->  Result (actual time=0.077..0.077 rows=1 loops=1)
  ->  Seq Scan on clients c (actual time=0.087..0.088 rows=5 loops=1)
        Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 1).col1)) AND (search ~~ '%garcia%'::text))
        Rows Removed by Filter: 20
        Buffers: shared hit=3
Planning Time: 0.055 ms
Execution Time: 0.095 ms
```

## Buscador general, tareas

```sql
select t.id, t.title from tasks t where t.deleted_at is null and t.search like '%valdemar%' and (t.assignee_id = :me or t.created_by = :me or exists (select 1 from cases c where c.id = t.case_id and (c.responsible_id = :me or exists (select 1 from case_lawyers acl where acl.case_id = c.id and acl.user_id = :me)))) limit 5
```

Antes:

```text
Limit (actual time=2.319..2.320 rows=0 loops=1)
  Buffers: shared hit=553
  InitPlan 19
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  InitPlan 20
    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
  ->  Seq Scan on tasks t (actual time=2.319..2.319 rows=0 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 19).col1) OR (InitPlan 20).col1) AND (search ~~ '%valdemar%'::text) AND ((assignee_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR (created_by = '45044…
        Rows Removed by Filter: 24021
        Buffers: shared hit=553
        SubPlan 9
          ->  Index Scan using cases_pkey on cases c (never executed)
                Index Cond: (id = t.case_id)
                Filter: (((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND ((responsible_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR EXISTS(SubPlan 3)))
                InitPlan 7
                  ->  Result (never executed)
                InitPlan 8
                  ->  Result (never executed)
                SubPlan 3
                  ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                        Index Cond: ((case_id = c.id) AND (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid))
                        Filter: ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1)
                        InitPlan 1
                          ->  Result (never executed)
                        InitPlan 2
                          ->  Result (never executed)
Planning Time: 0.255 ms
Execution Time: 2.341 ms
```

Ahora:

```text
Limit (actual time=4.857..4.858 rows=0 loops=1)
  Buffers: shared hit=24044
  InitPlan 13
    ->  Result (actual time=0.095..0.095 rows=1 loops=1)
  ->  Index Scan using ix_tasks_due on tasks t (actual time=4.857..4.857 rows=0 loops=1)
        Index Cond: (org_id = ANY ((InitPlan 13).col1))
        Filter: ((search ~~ '%valdemar%'::text) AND ((assignee_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR (created_by = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR EXISTS(SubPlan 6)))
        Rows Removed by Filter: 24016
        Buffers: shared hit=24044
        SubPlan 6
          ->  Index Scan using cases_pkey on cases c (never executed)
                Index Cond: (id = t.case_id)
                Filter: ((org_id = ANY ((InitPlan 5).col1)) AND ((responsible_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) OR EXISTS(SubPlan 2)))
                InitPlan 5
                  ->  Result (never executed)
                SubPlan 2
                  ->  Index Scan using case_lawyers_pkey on case_lawyers acl (never executed)
                        Index Cond: ((case_id = c.id) AND (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid))
                        Filter: (org_id = ANY ((InitPlan 1).col1))
                        InitPlan 1
                          ->  Result (never executed)
Planning Time: 0.300 ms
Execution Time: 4.881 ms
```

## Buscador general, documentos

```sql
select d.id, d.name from documents d where d.deleted_at is null and (f_norm(d.name) like '%garcia%' or exists (select 1 from document_chunks ch where ch.document_id = d.id and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', 'garcia'))) limit 5
```

Antes:

```text
Limit (actual time=10.095..10.096 rows=0 loops=1)
  Buffers: shared hit=5106
  InitPlan 7
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  InitPlan 8
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  ->  Seq Scan on documents d (actual time=10.095..10.095 rows=0 loops=1)
        Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 7).col1) OR (InitPlan 8).col1) AND ((f_norm(name) ~~ '%garcia%'::text) OR (ANY (id = (hashed SubPlan 6).col1))))
        Rows Removed by Filter: 4021
        Buffers: shared hit=5106
        SubPlan 6
          ->  Seq Scan on document_chunks ch (actual time=5.516..5.516 rows=0 loops=1)
                Filter: (((org_id = (InitPlan 4).col1) OR (InitPlan 5).col1) AND (tsv @@ '''garci'''::tsquery))
                Rows Removed by Filter: 20021
                Buffers: shared hit=5005
                InitPlan 4
                  ->  Result (actual time=0.001..0.001 rows=1 loops=1)
                InitPlan 5
                  ->  Result (actual time=0.000..0.000 rows=1 loops=1)
Planning Time: 0.177 ms
Execution Time: 10.111 ms
```

Ahora:

```text
Limit (actual time=8.558..8.559 rows=0 loops=1)
  Buffers: shared hit=5112
  InitPlan 5
    ->  Result (actual time=0.117..0.117 rows=1 loops=1)
  ->  Index Scan using ix_documents_client on documents d (actual time=8.558..8.558 rows=0 loops=1)
        Index Cond: (org_id = ANY ((InitPlan 5).col1))
        Filter: ((f_norm(name) ~~ '%garcia%'::text) OR (ANY (id = (hashed SubPlan 4).col1)))
        Rows Removed by Filter: 4017
        Buffers: shared hit=5112
        SubPlan 4
          ->  Seq Scan on document_chunks ch (actual time=4.064..4.064 rows=0 loops=1)
                Filter: ((org_id = ANY ((InitPlan 3).col1)) AND (tsv @@ '''garci'''::tsquery))
                Rows Removed by Filter: 20021
                Buffers: shared hit=5005
                InitPlan 3
                  ->  Result (actual time=0.113..0.114 rows=1 loops=1)
Planning:
  Buffers: shared hit=8
Planning Time: 0.376 ms
Execution Time: 8.575 ms
```

## Actividad reciente

```sql
select x.id, k.reference, x.title, u.full_name from case_activities x join cases k on k.id = x.case_id left join users u on u.id = x.user_id where x.deleted_at is null and k.deleted_at is null order by x.created_at desc limit 8
```

Antes:

```text
Limit (actual time=19.424..19.427 rows=8 loops=1)
  Buffers: shared hit=2238
  InitPlan 1
    ->  Result (actual time=0.002..0.003 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
  InitPlan 3
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
  InitPlan 5
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  InitPlan 6
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  ->  Sort (actual time=19.424..19.425 rows=8 loops=1)
        Sort Key: x.created_at DESC
        Sort Method: top-N heapsort  Memory: 27kB
        Buffers: shared hit=2238
        ->  Hash Left Join (actual time=1.679..15.531 rows=42480 loops=1)
              Hash Cond: (x.user_id = u.id)
              Buffers: shared hit=2238
              ->  Hash Join (actual time=1.661..11.114 rows=42480 loops=1)
                    Hash Cond: (x.case_id = k.id)
                    Buffers: shared hit=2236
                    ->  Seq Scan on case_activities x (actual time=0.008..4.537 rows=42480 loops=1)
                          Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1))
                          Rows Removed by Filter: 9
                          Buffers: shared hit=1886
                    ->  Hash (actual time=1.637..1.637 rows=8019 loops=1)
                          Buckets: 8192  Batches: 1  Memory Usage: 526kB
                          Buffers: shared hit=350
                          ->  Seq Scan on cases k (actual time=0.006..1.121 rows=8019 loops=1)
                                Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 3).col1) OR (InitPlan 4).col1))
                                Rows Removed by Filter: 11
                                Buffers: shared hit=350
              ->  Hash (actual time=0.016..0.017 rows=7 loops=1)
                    Buckets: 1024  Batches: 1  Memory Usage: 9kB
                    Buffers: shared hit=2
                    ->  Seq Scan on users u (actual time=0.013..0.015 rows=7 loops=1)
                          Filter: ((InitPlan 5).col1 OR (id = (InitPlan 6).col1) OR (ANY (id = (hashed SubPlan 12).col1)))
                          Rows Removed by Filter: 3
                          Buffers: shared hit=2
                          SubPlan 12
                            ->  Seq Scan on memberships m (actual time=0.003..0.005 rows=7 loops=1)
                                  Filter: ((org_id = (InitPlan 10).col1) OR (InitPlan 11).col1)
                                  Rows Removed by Filter: 4
                                  Buffers: shared hit=1
                                  InitPlan 10
                                    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
                                  InitPlan 11
                                    ->  Result (actual time=0.000..0.000 rows=1 loops=1)
Planning:
  Buffers: shared hit=10
Planning Time: 0.303 ms
Execution Time: 19.524 ms
```

Ahora:

```text
Limit (actual time=21.027..21.032 rows=8 loops=1)
  Buffers: shared hit=2238
  InitPlan 1
    ->  Result (actual time=0.110..0.110 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.082..0.083 rows=1 loops=1)
  InitPlan 3
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.002..0.002 rows=1 loops=1)
  ->  Sort (actual time=21.027..21.029 rows=8 loops=1)
        Sort Key: x.created_at DESC
        Sort Method: top-N heapsort  Memory: 27kB
        Buffers: shared hit=2238
        ->  Hash Left Join (actual time=2.364..17.544 rows=42480 loops=1)
              Hash Cond: (x.user_id = u.id)
              Buffers: shared hit=2238
              ->  Hash Join (actual time=2.230..12.892 rows=42480 loops=1)
                    Hash Cond: (x.case_id = k.id)
                    Buffers: shared hit=2236
                    ->  Seq Scan on case_activities x (actual time=0.117..5.684 rows=42480 loops=1)
                          Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 1).col1)))
                          Rows Removed by Filter: 9
                          Buffers: shared hit=1886
                    ->  Hash (actual time=2.092..2.093 rows=8019 loops=1)
                          Buckets: 8192  Batches: 1  Memory Usage: 526kB
                          Buffers: shared hit=350
                          ->  Seq Scan on cases k (actual time=0.089..1.497 rows=8019 loops=1)
                                Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 2).col1)))
                                Rows Removed by Filter: 11
                                Buffers: shared hit=350
              ->  Hash (actual time=0.131..0.132 rows=7 loops=1)
                    Buckets: 1024  Batches: 1  Memory Usage: 9kB
                    Buffers: shared hit=2
                    ->  Seq Scan on users u (actual time=0.127..0.130 rows=7 loops=1)
                          Filter: ((InitPlan 3).col1 OR (id = (InitPlan 4).col1) OR (ANY (id = (hashed SubPlan 8).col1)))
                          Rows Removed by Filter: 3
                          Buffers: shared hit=2
                          SubPlan 8
                            ->  Seq Scan on memberships m (actual time=0.110..0.112 rows=7 loops=1)
                                  Filter: (org_id = ANY ((InitPlan 7).col1))
                                  Rows Removed by Filter: 4
                                  Buffers: shared hit=1
                                  InitPlan 7
                                    ->  Result (actual time=0.105..0.106 rows=1 loops=1)
Planning:
  Buffers: shared hit=10
Planning Time: 0.416 ms
Execution Time: 21.121 ms
```

## Agenda del mes

```sql
select x.id, x.title, k.reference from appointments x left join cases k on k.id = x.case_id where x.deleted_at is null and x.starts_at >= now() - interval '15 days' and x.starts_at < now() + interval '15 days' and x.user_id = :me
```

Antes:

```text
Hash Right Join (actual time=0.705..1.572 rows=146 loops=1)
  Hash Cond: (k.id = x.case_id)
  Buffers: shared hit=457
  InitPlan 1
    ->  Result (actual time=0.003..0.003 rows=1 loops=1)
  InitPlan 2
    ->  Result (never executed)
  InitPlan 3
    ->  Result (actual time=0.001..0.002 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  ->  Seq Scan on cases k (actual time=0.006..0.472 rows=8019 loops=1)
        Filter: ((org_id = (InitPlan 3).col1) OR (InitPlan 4).col1)
        Rows Removed by Filter: 11
        Buffers: shared hit=350
  ->  Hash (actual time=0.697..0.697 rows=146 loops=1)
        Buckets: 1024  Batches: 1  Memory Usage: 19kB
        Buffers: shared hit=107
        ->  Seq Scan on appointments x (actual time=0.012..0.683 rows=146 loops=1)
              Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid) AND (starts_at >= (now() - '15 days'::interval)) AND (start…
              Rows Removed by Filter: 4862
              Buffers: shared hit=107
Planning:
  Buffers: shared hit=6
Planning Time: 0.211 ms
Execution Time: 1.595 ms
```

Ahora:

```text
Hash Right Join (actual time=0.293..1.117 rows=146 loops=1)
  Hash Cond: (k.id = x.case_id)
  Buffers: shared hit=373
  InitPlan 1
    ->  Result (actual time=0.104..0.104 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.083..0.083 rows=1 loops=1)
  ->  Seq Scan on cases k (actual time=0.086..0.601 rows=8019 loops=1)
        Filter: (org_id = ANY ((InitPlan 2).col1))
        Rows Removed by Filter: 11
        Buffers: shared hit=350
  ->  Hash (actual time=0.205..0.205 rows=146 loops=1)
        Buckets: 1024  Batches: 1  Memory Usage: 19kB
        Buffers: shared hit=23
        ->  Bitmap Heap Scan on appointments x (actual time=0.145..0.195 rows=146 loops=1)
              Recheck Cond: ((org_id = ANY ((InitPlan 1).col1)) AND (starts_at >= (now() - '15 days'::interval)) AND (starts_at < (now() + '15 days'::interval)) AND (deleted_at IS NULL))
              Filter: (user_id = '45044c30-618b-4fd3-937d-84ab8bf897c1'::uuid)
              Rows Removed by Filter: 581
              Heap Blocks: exact=17
              Buffers: shared hit=23
              ->  Bitmap Index Scan on ix_appointments (actual time=0.140..0.140 rows=727 loops=1)
                    Index Cond: ((org_id = ANY ((InitPlan 1).col1)) AND (starts_at >= (now() - '15 days'::interval)) AND (starts_at < (now() + '15 days'::interval)))
                    Buffers: shared hit=6
Planning:
  Buffers: shared hit=25
Planning Time: 0.287 ms
Execution Time: 1.135 ms
```

## Fragmentos de documentos por texto

```sql
select ch.id, d.name from document_chunks ch join documents d on d.id = ch.document_id where d.deleted_at is null and ch.tsv @@ websearch_to_tsquery('public.es_unaccent', 'penalización or 612') order by ts_rank_cd(ch.tsv, websearch_to_tsquery('public.es_unaccent', 'penalización or 612')) desc limit 60
```

Antes:

```text
Limit (actual time=30.306..30.311 rows=60 loops=1)
  Buffers: shared hit=5106
  InitPlan 1
    ->  Result (actual time=0.004..0.004 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 3
    ->  Result (actual time=0.001..0.001 rows=1 loops=1)
  InitPlan 4
    ->  Result (actual time=0.000..0.001 rows=1 loops=1)
  ->  Sort (actual time=30.306..30.308 rows=60 loops=1)
        Sort Key: (ts_rank_cd(ch.tsv, '''penalizacion'' | ''612'''::tsquery)) DESC
        Sort Method: top-N heapsort  Memory: 29kB
        Buffers: shared hit=5106
        ->  Hash Join (actual time=1.065..28.512 rows=20001 loops=1)
              Hash Cond: (ch.document_id = d.id)
              Buffers: shared hit=5106
              ->  Seq Scan on document_chunks ch (actual time=0.023..6.557 rows=20001 loops=1)
                    Filter: (((org_id = (InitPlan 1).col1) OR (InitPlan 2).col1) AND (tsv @@ '''penalizacion'' | ''612'''::tsquery))
                    Rows Removed by Filter: 20
                    Buffers: shared hit=5005
              ->  Hash (actual time=1.010..1.010 rows=4017 loops=1)
                    Buckets: 4096  Batches: 1  Memory Usage: 275kB
                    Buffers: shared hit=101
                    ->  Seq Scan on documents d (actual time=0.005..0.626 rows=4017 loops=1)
                          Filter: ((deleted_at IS NULL) AND ((org_id = (InitPlan 3).col1) OR (InitPlan 4).col1))
                          Rows Removed by Filter: 4
                          Buffers: shared hit=101
Planning:
  Buffers: shared hit=6
Planning Time: 0.289 ms
Execution Time: 30.373 ms
```

Ahora:

```text
Limit (actual time=31.071..31.075 rows=60 loops=1)
  Buffers: shared hit=5106
  InitPlan 1
    ->  Result (actual time=0.130..0.130 rows=1 loops=1)
  InitPlan 2
    ->  Result (actual time=0.103..0.103 rows=1 loops=1)
  ->  Sort (actual time=31.070..31.072 rows=60 loops=1)
        Sort Key: (ts_rank_cd(ch.tsv, '''penalizacion'' | ''612'''::tsquery)) DESC
        Sort Method: top-N heapsort  Memory: 29kB
        Buffers: shared hit=5106
        ->  Hash Join (actual time=1.288..29.336 rows=20001 loops=1)
              Hash Cond: (ch.document_id = d.id)
              Buffers: shared hit=5106
              ->  Seq Scan on document_chunks ch (actual time=0.152..7.312 rows=20001 loops=1)
                    Filter: ((org_id = ANY ((InitPlan 1).col1)) AND (tsv @@ '''penalizacion'' | ''612'''::tsquery))
                    Rows Removed by Filter: 20
                    Buffers: shared hit=5005
              ->  Hash (actual time=1.096..1.097 rows=4017 loops=1)
                    Buckets: 4096  Batches: 1  Memory Usage: 275kB
                    Buffers: shared hit=101
                    ->  Seq Scan on documents d (actual time=0.108..0.773 rows=4017 loops=1)
                          Filter: ((deleted_at IS NULL) AND (org_id = ANY ((InitPlan 2).col1)))
                          Rows Removed by Filter: 4
                          Buffers: shared hit=101
Planning:
  Buffers: shared hit=6
Planning Time: 0.278 ms
Execution Time: 31.140 ms
```
