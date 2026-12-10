# Event recurrence / Excel — migration handoff

Merge target: feat/event-recurrence-anniversaries. Parents: WIP 410b0c1 and main dc75955. This is a source-only merge. No production or local database has been accessed, modified or migrated by this session.

| Lineage | Main branch graph migration (unchanged) | Event recurrence and Excel (same SQL blob as WIP) |
|---|---:|---:|
| migration | V47 | V48 |
| committee-local-migration | V47 | V48 |
| local-donation-migration | V47 | V48 |
| fresh-upgrades | V43 | V44 |
| local-donation-fresh-upgrades | V44 | V45 |

## Before starting Backend

Check the actual database/profile and inspect the existing history using a read-only query:

```sql
SELECT installed_rank, version, script, success
FROM public.flyway_schema_history
ORDER BY installed_rank DESC;
```

If the previous WIP migration named event_recurrence_and_excel was already applied at V47 (canonical/committee/donation), V43 (fresh) or V44 (local donation fresh), do not start this merged branch against that database. Its version is now reserved for the main branch graph migration. Do not use Flyway repair, clean, history edits, or destructive reset to bypass the conflict. Preserve the DB and original commit; use a new isolated test database or coordinate a reviewed backup/restore migration plan for data that must be retained. If WIP was never applied, normal migration from the matching upstream lineage should apply the branch graph migration first, then recurrence/Excel. Verify on isolated DB before any deployment.

## Verification still required

- Run Maven compile and all relevant Event, EventFinance, Donation, genealogy and migration history tests.
- Exercise all five PostgreSQL lineages with disposable databases, validating checksums and Hibernate mappings. Do not run tests requiring database creation against production.
- No business implementation for generic recurrence or Excel import/export yet; current schema and dependency only. Do not advertise them as functional.
