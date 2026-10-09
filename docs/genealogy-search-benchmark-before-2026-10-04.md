# PostgreSQL genealogy benchmark

Date: 2026-10-04. Synthetic balanced parent DAG, sequential HTTP through MockMvc + JWT. No remote services.

DB: PostgreSQL 17.10 on x86_64-windows, compiled by msvc-19.44.35227, 64-bit
Java: 22.0.2; processors: 28

| Nodes | Endpoint/query | Samples | p50 ms | p95 ms | Max SQL queries | Heap delta MiB | Result |
|---:|---|---:|---:|---:|---:|---:|---|
| 10000 | search q=nguyen van 09999 | 20 | 19.7 | 24.1 | 6 | 9.5 | SCOPE_COMPLETE |
| 10000 | search q=nguyen van | 20 | 24.8 | 28.4 | 6 | 12.5 | SCOPE_COMPLETE |
| 10000 | search q=empty | 20 | 10.8 | 15.0 | 6 | 4.0 | SCOPE_COMPLETE |
| 10000 | kinship siblings | 20 | 2453.0 | 2669.1 | 9 | 66.6 | RESOLVED |
| 10000 | kinship root to last | 20 | 2622.5 | 2683.4 | 9 | 154.0 | RESOLVED |

<details><summary>EXPLAIN 10000 (representative predicate, not full Criteria ranking)</summary>

```text
Limit  (cost=396.41..396.41 rows=1 width=8) (actual time=2.241..2.242 rows=1 loops=1)
  Buffers: shared hit=213
  ->  Sort  (cost=396.41..396.41 rows=1 width=8) (actual time=2.241..2.241 rows=1 loops=1)
        Sort Key: id
        Sort Method: quicksort  Memory: 25kB
        Buffers: shared hit=213
        ->  Seq Scan on family_members  (cost=0.00..396.40 rows=1 width=8) (actual time=2.233..2.233 rows=1 loops=1)
              Filter: ((NOT archived) AND ((normalized_name)::text ~~ '%nguyen%'::text) AND ((normalized_name)::text ~~ '%09999%'::text) AND (family_tree_id = '256'::bigint))
              Rows Removed by Filter: 10479
              Buffers: shared hit=213
Planning Time: 0.115 ms
Execution Time: 2.252 ms
```
</details>

| 50000 | search q=nguyen van 09999 | 20 | 42.3 | 46.1 | 6 | 10.0 | SCOPE_COMPLETE |
| 50000 | search q=nguyen van | 20 | 68.9 | 71.1 | 6 | 11.0 | SCOPE_COMPLETE |
| 50000 | search q=empty | 20 | 12.2 | 12.7 | 6 | 10.0 | SCOPE_COMPLETE |
| 50000 | kinship siblings | 20 | 9029.4 | 9180.6 | 9 | 132.8 | SEARCH_LIMIT_REACHED |
| 50000 | kinship root to last | 20 | 9120.0 | 9234.8 | 9 | 155.3 | SEARCH_LIMIT_REACHED |

<details><summary>EXPLAIN 50000 (representative predicate, not full Criteria ranking)</summary>

```text
Limit  (cost=2115.46..2115.47 rows=5 width=8) (actual time=11.646..11.647 rows=1 loops=1)
  Buffers: shared hit=1232
  ->  Sort  (cost=2115.46..2115.47 rows=5 width=8) (actual time=11.645..11.645 rows=1 loops=1)
        Sort Key: id
        Sort Method: quicksort  Memory: 25kB
        Buffers: shared hit=1232
        ->  Seq Scan on family_members  (cost=0.00..2115.40 rows=5 width=8) (actual time=2.711..11.631 rows=1 loops=1)
              Filter: ((NOT archived) AND ((normalized_name)::text ~~ '%nguyen%'::text) AND ((normalized_name)::text ~~ '%09999%'::text) AND (family_tree_id = '257'::bigint))
              Rows Removed by Filter: 50479
              Buffers: shared hit=1232
Planning Time: 0.146 ms
Execution Time: 11.663 ms
```
</details>


3 warmup + 20 measured calls per case. SQL counts use Hibernate prepareStatementCount and include auth/scope/count. Heap delta is peak observed used-heap minus start without forced GC; not retained-memory measurement. 50k kinship must report SEARCH_LIMIT_REACHED under the declared 10k source-node cap. Run concurrent correctness tests separately; these latency values are single-client, not production capacity.
