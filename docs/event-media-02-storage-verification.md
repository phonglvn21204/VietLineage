# EVENT-MEDIA-02: kiem chung storage that

## Pham vi

Kiem chung luong Event private media hien co bang Tomcat/curl.exe, PostgreSQL 16 va MinIO native co lap. `StorageService`, `S3StorageServiceImpl`, `PrivateMediaObjects`, S3 client/presigner va API nghiep vu la implementation that, khong stub ket qua storage. Wrapper test chi quan sat transaction va reservation; khong gia lap PUT/HEAD/COPY/GET.

Khong doi production Java, API, schema, V1, POM, application configuration hoac ERD. Khong doc `.env`, khong dung DB/bucket/tai khoan that, khong restart IntelliJ, khong commit/push. Mail, Twilio, Goong va evidence storage mock; khong gui email/SMS hay goi cloud provider. `research/` van untracked.

## Moi truong

- Java 17.0.16 / Maven 3.9.9.
- Docker engine pipe khong kha dung. Khong khoi dong/reset Docker; dung binary native trong TEMP.
- PostgreSQL **16.15**: initdb/pg_ctl, cluster TEMP moi, loopback **15437**. Hai DB fake rieng cho full regression va HTTP, ten `genealogy_media02_<UUID>_full`/`_http`; Flyway V1 tren DB rong, Hibernate validate. Khong dung cac DB local/production da co.
- MinIO duoc build tu [release source chinh thuc](https://github.com/minio/minio/releases/tag/RELEASE.2025-10-15T17-29-55Z), cung tag voi Dockerfile hien co. Commit **9e49d5e7a648f00e26f2246f4dc28e6b07f8c84a**; module **v0.0.0-20251015172955-9e49d5e7a648**. `--version` thuc te la **DEVELOPMENT.GOGET**, runtime **go1.24.11 windows/amd64**, khong gia nhan binary nay la official prebuilt release. Binary SHA256 **FD9B90E7ACBD1BB3E895AE4770AAE7581922E45B917A16833451DB8D122EEA38**.
- Go ZIP tu [go.dev](https://go.dev/dl/), checksum doi chieu metadata official: **39f6267b6bb2a1c0daa83f563b3bf0a1a3e49925ecf6da854f7ff7d5e78d6968**. Source/module cache, binary va provenance giu trong `%TEMP%\vietlineage-media02-tools-20261011`, khong dua vao repository.
- MinIO API port **19036**, tat browser/call-home/update. Windows runtime mo ca **127.0.0.1** va **::1** cung PID; runner kiem moi listener deu loopback va thuoc process do runner tao. Khong bind public interface.
- Hai bucket fake `vl-media02-public`/`vl-media02-private` tren data directory moi. Chi bucket public co anonymous GetObject policy de lam positive control cho uploader cu. Bucket private khong co public policy, versioning ENABLED va probe object anonymous GET **403/AccessDenied** truoc khi bat private confirmation trong backend test.
- Credential/JWT/OTP sinh ngau nhien, khong ghi vao code/bao cao; credential chi truyen qua process environment, token va signed URL qua curl stdin, khong qua command line. Body JSON UTF-8 khong BOM/raw binary dung `--data-binary @file`; artifacts tung request duoc doc vao RAM va don dep.

## Ket qua

| Luot | So kiem tra | Ket qua |
|---|---:|---|
| H2 fast `clean install`, UTC + halt-on-DDL-error | **1114/1114**, 91 suites | **BUILD SUCCESS**, 0 fail/error/skip, 0 DDL marker |
| PostgreSQL 16 full `clean install`, UTC + halt-on-DDL-error | **1159/1159**, 95 suites, du 45 tagged cases | **BUILD SUCCESS**, 0 fail/error/skip, 0 DDL marker |
| HTTP/S3 live local, luot doc lap sau sua harness | **62/62**, 80 curl requests counted | **PASS**, 0 FAIL/BLOCKED |
| HTTP/S3 live local, chay lai sau PG full build cuoi | **62/62**, 80 curl requests counted | **PASS**, 0 FAIL/BLOCKED |
| Runner safety negative checks | **6/6** | PASS |

62 la cac case/check ket hop HTTP status, JSON/headers/bytes, SQL state va transaction observation; khong phai 62 JUnit tests hay 62 endpoint. Counter 80 gom curl API/object/preflight/setup trong harness, khong gom anonymous provisioning probe, readiness probes hoac HTTP requests noi bo AWS SDK. Ba tai khoan fake duoc register -> verify-email qua mailbox mock -> login **HTTP 200**, `/me` va principal ID khac nhau duoc assert; khong seed truc tiep password/emailVerified.

Maven totals gom ca unit tests va DB integration; khong goi tat ca tests cua mot luot postgres la database-specific tests. Standalone live class co explicit opt-in, khong duoc Surefire default selection tu dong chay hay goi provider trong suite thuong.

H2 fast loai cong khai **45** tagged cases `postgres-concurrency`; day khong phai full H2, bang chung PostgreSQL race hay ban sua H2 FK anomaly. Khong cong cac luot lap thanh mot tong test duy nhat. H2 regression khong doi production source; mot so chinh sua sau do chi o standalone harness (public control, CORS expectation va legacy setup envelope), duoc recompile/chay that rieng. PostgreSQL full rebuild harness cuoi va chay du bon suite tagged: Event **31/31**, anniversary **1/1**, notification **3/3**, media **10/10**, tat ca 0 fail/error/skip. Tagged totals khong dong nghia tat ca case deu la race; bao gom fault injection/DB observation da mo ta o bao cao truoc. Thoi gian H2 clean install **08:03**, PG full **08:16**.

| Case IDs | Bang chung |
|---|---|
| 01-03 | Generic public uploader cu HTTP 200, PUT that 200 va anonymous public GET 200/byte match; khong doi logic uploader |
| 04-10 | Khong JWT 401, member write 403, outsider read 404, zero/over-20MiB/SVG 400; khong tao ticket bi tu choi |
| 11-18 | Ticket 201, PUT TTL 300 giay va headers canonical/bound size; CORS allowed origin preflight 204, origin la khong co ACAO; sua MIME/Content-Length bi 403; PUT that 200, member finalize 403 |
| 19-29 | HEAD/conditional COPY/HEAD that -> finalize 200/version+1/VERIFIED/link; draft kin; signed GET hash/MIME/attachment dung; anonymous pending/sealed va GET signature doi sang PUT deu 403; PUT cu doi pending khong doi sealed; stale ETag COPY bi **412/PreconditionFailed** |
| 30-44 | Retry giu asset/version; publish/member list allowlist/count dung; outsider download 404; unlink 204 khong xoa asset/file, cap URL moi 404; URL da cap van GET 200 trong TTL; retry khong tu reattach, reattach cung Event 200/cross-Event 404 |
| 45-49 | Bypass PUT signature bang operator fixture de dua metadata sai: HEAD size/MIME -> 409, claim ve PENDING/no link; sua pending qua PUT goc -> finalize 200 |
| 50-53 | Dung 20 MiB: ticket 201, PUT 200, finalize 200, GET 200 va SHA256 byte match. Fixture synthetic padded; khong la test scanner/decode anh |
| 54-59 | Privacy process that vao REQUIRES_MANUAL_REVIEW; owner/member download/list 404, unlink 409; evidence provider khong bi goi |
| 60-62 | Cho wall-clock GET TTL that: GET 403/AccessDenied sau han; provider entry khong trong DB TX; connection DB doc lap thay ticket PENDING/claim VERIFYING va token da commit truoc provider |

Safety checks: tu choi output trong repo, output da ton tai, port dang ban, main thieu opt-in, DB sai mau va endpoint storage ngoai loopback. Khong tao service hay dung process co san de qua guard.

Intermediate diagnostics (khong ghi nhu PASS cuoi): hai luot dau dung tai listener guard truoc HTTP vi harness doi dung mot IPv4 listener, trong khi Windows MinIO co hai loopback listener cung PID; doi guard kiem ownership/loopback cua **tat ca** listener, khong cho public bind. Luot tiep theo public control 3 case PASS roi dung tai setup Clan envelope: source legacy tra HTTP 201/body.status 200. Sua expectation chi cho Clan create/add-member va FamilyTree create, giu assert status HTTP va Event envelope strict. Khong sua nghiep vu de lam test xanh. Moi luot runner deu dong owned processes.

## Chay lai

Runner opt-in: `scripts/Verify-EventMediaStorage.ps1`. Can PG16 bin, Java17, Maven va MinIO exe build tu nguon official; khong nhan URL/password cloud.

```powershell
.\scripts\Verify-EventMediaStorage.ps1 `
  -PgBin '<PG16-bin>' -MinioExe '<official-source-built-minio.exe>' `
  -JavaHome '<Java17-home>' -Maven '<mvn.cmd>'
```

Default chay H2 fast -> PG full -> live HTTP. `-HttpOnly` chi compile/live, khong bao suite Maven PASS. `-SkipH2` van PG full/live, ghi ro H2 **NOT RUN** cho luot do; khong dung lieu do thay ket qua H2 doc lap. OutputRoot phai moi va nam trong TEMP; port ban thi dung, khong kill server cu. `finally` dung chi MinIO/cluster cua runner, restore environment va doi chieu hash cac file protected. Giu evidence synthetic trong TEMP; khong xoa research hay du lieu co san.

Evidence H2: `%TEMP%\vietlineage-media02-h2-20261011` (log + copied XML reports). Live HTTP PASS: `%TEMP%\vietlineage-media02-http-final-20261011`. Full PG/repeated live release PASS: `%TEMP%\vietlineage-media02-release-20261011` (results.json, reports, pg-full.log, storage-http.log, minio-version.txt, shutdown.log). Luot release dung `-SkipH2` vi H2 da chay doc lap truoc do, results.json ghi ro NOT RUN chu khong gia lap H2 PASS. Module/binary provenance: TEMP tools root neu tren. Runner exit **0**, owned MinIO/PostgreSQL da dung; **0 listener** tren 15437/19036/19037 va khong con postmaster.pid cua cluster release.

## Gioi han va buoc tiep

- **AWS S3/R2 staging/production NOT TESTED.** MinIO local voi path-style HTTP va root credential fake khong chung minh cloud IAM least privilege, TLS, virtual-host routing, bucket policy/versioning/object lock/lifecycle/CORS. Khong coi historical Docker MinIO smoke la bang chung provider nay.
- Browser FE chua co; day la protocol preflight qua curl, khong phai browser E2E. Khong sua CORS backend dev permissive.
- PUT TTL 300 giay duoc assert tu signature va response; **PUT wall-clock expiry 5 phut NOT TESTED**. GET expiry 60 giay da test that. URL da cap khong bi thu hoi tuc thi sau unlink/hold, file da tai khong the thu hoi.
- Metadata/hash byte match khong chung minh magic bytes/decode, malware scan hoac EXIF sanitization. Chi test PNG metadata va synthetic 20 MiB payload live; JPEG/WebP/GIF co regression/mock, chua co live round-trip rieng.
- Khong lam purge/lifecycle/quota/cross-Event sharing. Unlink giu binary/asset; privacy hold an access, khong la chung minh binary erasure. Can chot retention/purge/EXIF/scan truoc upload anh that cua gia dinh.
- Khong backup/restore lai, test multi-instance load hoac rollout DB da co. V1/applied history giu nguyen; khong migration moi.

File thay doi cua phien: standalone `EventMediaStorageHttpVerification.java`, `Verify-EventMediaStorage.ps1`, bao cao nay, lien ket trong bao cao media truoc va `memory.md`. Cac thay doi 01A-02/media da co duoc giu nguyen.

Git cuoi: branch `feat/clan-member-onboarding`, HEAD `985bb692b8fd275086d4c7160f1f2c0c524c414d`; dirty changes cu va moi giu nguyen, **0 staged**, khong commit/push. `research/` khong co tracked/staged file. `git diff --check` sach. Hash production EventMediaServiceImpl/PrivateMediaObjects/S3StorageServiceImpl va hai V1 snapshots giu nguyen so voi dau luot kiem chung.
