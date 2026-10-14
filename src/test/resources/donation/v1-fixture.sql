-- Only for a fresh, dedicated PostgreSQL 16 rehearsal. No real accounts or PII.
insert into users(id, created_at, updated_at, email, password_hash, status)
values (9100001, '2026-01-01', '2026-01-01', 'donation-fixture@example.invalid', 'unused-fixture', 'ACTIVE');
insert into clans(id, created_at, updated_at, code, name, owner_id)
values (9100001, '2026-01-01', '2026-01-01', 'DONATION-FAKE-A', 'Synthetic clan A', 9100001),
       (9100002, '2026-01-01', '2026-01-01', 'DONATION-FAKE-B', 'Synthetic clan B', 9100001);
insert into events(id, created_at, updated_at, clan_id, name)
values (9100001, '2026-01-01', '2026-01-01', 9100001, 'Synthetic draft A'),
       (9100002, '2026-01-01', '2026-01-01', 9100002, 'Synthetic draft B');
insert into donations(id, created_at, updated_at, amount, currency, donated_at, message, status, clan_id, donor_id, event_id)
values (9100001, '2026-01-01', '2026-01-01', 10.25, 'VND', null, 'Synthetic legacy fraction', 'SUCCESS', 9100001, 9100001, 9100001),
       (9100002, '2026-01-01', '2026-01-01', 0, null, null, null, null, 9100001, 9100001, null),
       (9100003, '2026-01-01', '2026-01-01', -1, 'USD', null, 'Synthetic negative legacy', 'FAILED', 9100001, 9100001, null),
       (9100004, '2026-01-01', '2026-01-01', 100, 'VND', '2026-01-01', 'Synthetic legacy refund', 'REFUNDED', 9100001, 9100001, null);
