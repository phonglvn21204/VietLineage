# PostgreSQL genealogy benchmark

Date: 2026-10-04. Synthetic balanced parent DAG, sequential HTTP through MockMvc + JWT. No remote services.

DB: PostgreSQL 17.10 on x86_64-windows, compiled by msvc-19.44.35227, 64-bit
Java: 22.0.2; processors: 28

| Nodes | Endpoint/query | Samples | p50 ms | p95 ms | Max SQL queries | Heap delta MiB | Result |
|---:|---|---:|---:|---:|---:|---:|---|
| 10000 | search q=nguyen van 09999 | 20 | 21.1 | 24.4 | 6 | 9.0 | SCOPE_COMPLETE |
| 10000 | search q=nguyen van | 20 | 26.0 | 27.9 | 6 | 12.0 | SCOPE_COMPLETE |
| 10000 | search q=empty | 20 | 11.6 | 13.8 | 6 | 10.5 | SCOPE_COMPLETE |
| 10000 | kinship siblings | 20 | 324.2 | 349.3 | 9 | 151.9 | RESOLVED |
| 10000 | kinship root to last | 20 | 324.2 | 351.1 | 9 | 108.0 | RESOLVED |

<details><summary>EXPLAIN 10000 (representative predicate, not full Criteria ranking)</summary>

```text
Limit  (cost=389.79..389.79 rows=1 width=8) (actual time=2.316..2.317 rows=1 loops=1)
  Buffers: shared hit=210
  ->  Sort  (cost=389.79..389.79 rows=1 width=8) (actual time=2.315..2.315 rows=1 loops=1)
        Sort Key: id
        Sort Method: quicksort  Memory: 25kB
        Buffers: shared hit=210
        ->  Seq Scan on family_members  (cost=0.00..389.78 rows=1 width=8) (actual time=2.303..2.304 rows=1 loops=1)
              Filter: ((NOT archived) AND ((normalized_name)::text ~~ '%nguyen%'::text) AND ((normalized_name)::text ~~ '%09999%'::text) AND (family_tree_id = '141'::bigint))
              Rows Removed by Filter: 10272
              Buffers: shared hit=210
Planning Time: 0.126 ms
Execution Time: 2.328 ms
```
</details>

| Nodes | Endpoint/query | Samples | p50 ms | p95 ms | Max SQL queries | Heap delta MiB | Result |
|---:|---|---:|---:|---:|---:|---:|---|
| 50000 | search q=nguyen van 09999 | 20 | 42.2 | 47.1 | 6 | 11.0 | SCOPE_COMPLETE |
| 50000 | search q=nguyen van | 20 | 71.3 | 73.1 | 6 | 11.5 | SCOPE_COMPLETE |
| 50000 | search q=empty | 20 | 11.4 | 13.1 | 6 | 10.0 | SCOPE_COMPLETE |
| 50000 | kinship siblings | 20 | 294.0 | 345.7 | 9 | 75.0 | SEARCH_LIMIT_REACHED |
| 50000 | kinship root to last | 20 | 310.5 | 331.8 | 9 | 104.4 | SEARCH_LIMIT_REACHED |

<details><summary>EXPLAIN 50000 (representative predicate, not full Criteria ranking)</summary>

```text
Limit  (cost=2110.84..2110.85 rows=5 width=8) (actual time=7.303..7.304 rows=1 loops=1)
  Buffers: shared hit=1231
  ->  Sort  (cost=2110.84..2110.85 rows=5 width=8) (actual time=7.303..7.303 rows=1 loops=1)
        Sort Key: id
        Sort Method: quicksort  Memory: 25kB
        Buffers: shared hit=1231
        ->  Seq Scan on family_members  (cost=0.00..2110.78 rows=5 width=8) (actual time=1.658..7.294 rows=1 loops=1)
              Filter: ((NOT archived) AND ((normalized_name)::text ~~ '%nguyen%'::text) AND ((normalized_name)::text ~~ '%09999%'::text) AND (family_tree_id = '142'::bigint))
              Rows Removed by Filter: 50272
              Buffers: shared hit=1231
Planning Time: 0.088 ms
Execution Time: 7.315 ms
```
</details>


3 warmup + 20 measured calls per case. SQL counts use Hibernate prepareStatementCount and include auth/scope/count. Heap delta is peak observed used-heap minus start without forced GC; not retained-memory measurement. 50k kinship must report SEARCH_LIMIT_REACHED under the declared 10k source-node cap. Run concurrent correctness tests separately; these latency values are single-client, not production capacity.

Host: Windows, Intel Core i7-14700F (20 cores/28 threads), RAM 31.8 GiB; JVM -Xmx2g. Fixture inserts in this repeat used JDBC reWriteBatchedInserts=true; measured endpoints are selects.
