# EVENT-01E.2 - Baseline cho database moi

Ngay 11/10/2026. Chi danh cho PostgreSQL 16 rong, chua deploy. Khong ap V1 nay
vao DB local/test da co checksum V1 cu; khong repair hoac sua Flyway history.

V1 them event_type/status/version va bon named checks. Snapshot V1 cu bat bien
nam o src/test/resources/event/legacy-baseline, SHA256
28547AAB7FC6CECA5FF29516479DA1B0D1D2E71F2ECF74636D93E296D5F47E40.
Upgrade verification dung snapshot nay; baseline verification dung V1 hien tai.
Runner mac dinh khong con su dung DDL rehearsal cho DB moi.

Gate thuc thi tren cluster TEMP moi, loopback 15436, PostgreSQL 16.15 native:

| Luot | PASS | Fail/Error/Skip |
|---|---:|---|
| V1 cold-start focused | 1/1 | 0/0/0 |
| PG16 focused UTC | 350/350 | 0/0/0 |
| PG16 range Asia/Ho_Chi_Minh | 16/16 | 0/0/0 |
| H2 fast clean install | 1012/1012 | 0/0/0 |
| V1 cold-start full | 1/1 | 0/0/0 |
| PG16 full clean install | 1043/1043 | 0/0/0 |

Maven BUILD SUCCESS tat ca luot. Full PG16 co du 31 concurrency cases.
H2 fast cong khai excludedGroups=postgres-concurrency, khong la full H2 hay
bang chung sua H2 FK anomaly. Curl backend test rieng 48/48 PASS, 77 requests;
provider mocked. Flyway migrate/validate -> Hibernate validate -> suite/HTTP
khong rehearsal. Bon checks va FK duoc query that; SQLSTATE duoc assert.
Backup/restore fixture fake: counts 6,1,1,1,1,4 khop tren DB restore moi.

Evidence: C:\Users\ngocp\AppData\Local\Temp\vietlineage-event-be-4dfex44e\baseline-gate.
Runner exit 0, cluster rieng da dung. Khong dong IntelliJ/DB nguoi dung.
PG17, artifact IntelliJ/production, provider that NOT TESTED. Khong commit/push.
Day la gate truoc khi them lich gio/reminder; khong thay the gate sau cac task do.
V1 duoc bo sung tiep occurrence/rule/preference/jobs cho DB moi o EVENT-02;
ket qua cold-start va full tren source cuoi o [bao cao backend 02](event-02-backend-report.md).
