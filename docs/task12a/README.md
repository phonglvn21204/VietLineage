# Task 12A — Existing Location model upgrade (do not create a duplicate table)

Source inspection: `Location` and `locations` **already exist** and belong to `Clan`; `Event` already references `Location`. This patch preserves all those links and the existing field types (Double latitude/longitude, 255-char description).

Changes: add `location_type` enum and `visibility` enum with privacy-safe defaults; update the future-empty-DB `V1__baseline.sql`; add H2 JPA model tests; provide manual SQL for CURRENT PG16 because Flyway is off. No Controller, Service, Goong integration or permission bypass in Task 12A.

**Do not blindly overwrite files if the working repo changed after source export.** Compare each patch file to the current repo before copying. `V1__baseline.sql` currently differs from the live PG schema in other modules and is not ready to enable Flyway; Task 12A does NOT change Flyway or ddl-auto.

Before applying entity changes to PG16, back up DB and run `docs/task12a/PG16_existing_locations_upgrade.sql` if the real DB has the old schema. If the DB is disposable test-only, a fresh DB can instead be initialized by JPA update; do not assume production databases are disposable.

Status: code generated from uploaded source, NOT locally Maven-tested in this environment. Run Maven and PG16 tests on your own machine.
