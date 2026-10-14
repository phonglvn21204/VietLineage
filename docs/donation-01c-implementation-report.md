# DONATION-01C - Bao cao API tai khoan nhan va campaign

Ngay: 11/10/2026. Branch `feat/clan-member-onboarding`;
HEAD `dc59abeea929bc4a958d7f6337552a738d505c6c`, khong stage/commit/push.

Contract chi tiet: [API 01C](donation-01c-api-contract.md), ke thua
[nghiep vu 01A](donation-01a-business-api-contract.md) va
[schema 01B](donation-01b-model-schema-plan.md).

## Pham vi da trien khai

- Muoi routes JWT: create/list/PATCH fund account; create/list/detail/PATCH/open/close/cancel campaign.
  Owner duoc xac dinh tu persisted clan.owner_id, khong tu role label/receiver.
  User ACTIVE; owner khong can membership; member ACTIVE chi doc campaign eligible khong DRAFT.
- Bank source/account identity exact va bat bien, giu leading zero. Holder/enabled PATCH
  append snapshot trong cung transaction voi account version; snapshot campaign cu khong retarget.
  Verification basis la OWNER_DECLARED_NOT_BANK_VERIFIED, khong chung minh ngan hang xac minh.
- Campaign DRAFT partial metadata, OPEN required purpose/rules/support/window/current enabled
  account snapshot va Event PUBLISHED/shareable neu co. DRAFT->OPEN->CLOSED, cancel tu ba state;
  khong reopen. Freeze published terms; supportContact van PATCH duoc o OPEN/CLOSED.
- Current Event/reference privacy hold/erasure/visibility duoc kiem; SQL detail/content/count
  dung chung ACL truoc paging, read REPEATABLE_READ. DTO campaign khong donor/ledger/bank fields.
- Strict raw JSON object/duplicate/unknown/trailing/coercion/date/version va query allowlist,
  bounded paging, no-store response/error; khong doi ObjectMapper/SecurityConfig chung.
- Lock scalar IDs theo tree tang dan -> Event -> Location -> fund account -> Campaign;
  refresh sau lock va recheck reference/version. Resolve candidate references truoc mutate.
- Chi exact named identity unique uk_fund_account_identity voi SQLSTATE23505 duoc map409.
  Unknown constraint/SQLSTATE/error khong duoc doi thanh conflict gia, response500 sanitized.

Khong co claim, proof upload, doi soat, bank reference, refund request/completed transfer,
issue/correction/consent, totals tien, QR, bank initiation, custody hoac Donation notification.
CLOSE/CANCEL khong tu tao refund/allocation/ledger. Khong sua V1/V2/config/POM/ERD.

## Ket qua cuoi tren source da sua

| Luot thuc thi | Tests / suites | Fail/Error/Skip | BUILD / exit / time |
|---|---:|---|---|
| H2 fast clean install, JVM UTC | 1327 / 100 | 0/0/0 | SUCCESS / 0 / 05:53 |
| PostgreSQL16.15 full clean install, JVM UTC | 1376 / 105 | 0/0/0 | SUCCESS / 0 / 03:43 |
| H2 configuration + window clean test, JVM Asia/Ho_Chi_Minh | 97 / 2 | 0/0/0 | SUCCESS / 0 / 01:02 |

Ca ba luot co XML totals khop aggregate Maven va 0 DDL/schema error markers.
97 case Asia la chay lai 90 configuration + 7 window, khong cong vao tong test duy nhat.

H2 fast excludedGroups=postgres-concurrency cong khai, groups rong, khong la full unfiltered H2.
So testcase XML cua PG so voi H2 khac dung49, H2-only0: Donation configuration4,
Event anniversary1, Event concurrency31, Event media10, Notification3. Ca49 da chay trenPG,
khong goi la H2 PASS/skipped; mot so case cu la fault injection/FK gate, khong49 race tai chinh.

PG full chay groups/excludedGroups rong, Flyway enabled/Hibernate validate, DB moi rong.
H2 dung in-memory DB moi/Flyway false/Hibernate update, khong thay runtime config tren disk.
Ca hai clean install co halt-on-DDL-error, context cache8, min-idle0, scheduler off,
skipTests/maven.test.skip=false. Provider env that bi bo khoi process test; test secrets sinh RAM.

### Test01C moi

| Suite | Cases | Bang chung |
|---|---:|---|
| DonationConfigurationIntegrationTest | 90 | PASS ca H2/PG, them luot Asia; HTTP MockMvc qua JWT/security va assert DB |
| DonationConstraintViolationTest | 10 | PASS ca H2/PG; exact name/state va unknown500/no-store/sanitization |
| DonationConfigurationConcurrencyTest | 4 | PASS PostgreSQL16.15; excluded khoi H2 fast |

104 case01C moi oPG; H2 fast co100 case moi. Module Donation trong PG full gom215 case
core/model/API/integration/concurrency, khong215 SQL constraint tests hoac financial E2E.
Full suite con co AUTH-01/security, Event, Location, merge/privacy va cac regression khac.

90 configuration cases cover owner/member/membership status/cross-clan, no JWT/invalid JWT/
inactive caller, owner khong membership, missing owner fail-closed, snapshot history/noop/stale
version, account reuse/disable/stale snapshot, merged candidate atomicity, nullable DRAFT,
published frozen terms, lifecycle audit, required OPEN metadata/expired/future window,
Event state/Location visibility/restricted member/hold, paging content/count, malformed raw
JSON/query/MIME va combined reference/content PATCH chi consume mot version.
Fixture privacy hold cua01C la scenario setup; real privacy-flow regression8 case cung chay
trong full suite. Khong coi scenario setup la financial erasure flow da implement.
Mocks Twilio/mail/Goong/storage/evidence assert khong interaction trong configuration fixture.

Bon case concurrency dung request/transaction/physical connection rieng, CyclicBarrier co
timeout, Futures timeout, khong sleep va khong outer test transaction. Kiem response va DB sau commit:

1. Hai account PATCH cung version: mot200/mot409, version tang mot, snapshot/winner dung.
2. Hai campaign PATCH cung version: mot200/mot409, version tang mot, khong lost update.
3. OPEN/CANCEL cung version: mot200/mot409, state/audit/version hop le.
4. Hai clan tao cung identity moi: mot201/mot409, mot identity/fund, transaction thua rollback.

Day la configuration races, chua la claim/review/refund/intake/consent races.

## Loi da tai hien va sua dung pham vi

1. `DonationConfigurationController`: text/plain expected415 nhung actual500.
   consumes=application/json loai handler truoc selection, scoped Donation advice khong duoc chon;
   global handler hien co map exception thanh500. Bo consumes chi o controller Donation va
   validate Content-Type trong selected handler bang DonationException415. Khong sua global handler.
2. `DonationCampaignServiceImpl.update`: PostgreSQL regression PATCH cung luc Event, fund va content
   expected version1 nhung actual2. Set Event truoc native fund lock query lam Hibernate auto-flush,
   apply content sau do flush lan hai. Resolve Event/snapshot truoc khi dirty entity, mutate/flush
   mot lan; giu nguyen assertion version1. Regression PASS H2/PG/Asia tren source cuoi.

Evidence cac luot do (khong bi xoa hay dem thanh PASS): H2 focused dau testCompile fail do
fixture enum PRIVATE khong ton tai (enum thuc RESTRICTED); H2 focused tiep230 tests/0F/1E do
fake PUBLISHED Event thieu startTime; sua fixture theo constraint hien co, khong sua Event.
PG focused dau272 tests/1F/0E (MIME), bon configuration races PASS. PG regression auto-flush
truoc fix1test/1FAIL. Cuoi cung full H2/PG va Asia deu0F/0E; khong dung XML cu de tang count.

## PostgreSQL thuc va constraint verification

Native PostgreSQL **16.15**, initdb UTF8/localeC tao data directory TEMP moi, listen chi
127.0.0.1:15439, role test vl_donation_test, trust chi loopback/cluster tam. Khong Docker,
khong dung DB da co. Hai DB moi donation01c_focused va donation01c_full; full empty-public
va owned data_directory gate truoc run. Khong connect vietlineage_test15433/localhost5432.

Postflight truy van metadata that:

- server_version16.15, Flyway history1/2 success=true,57 application/join tables (khong dem history).
- uk_fund_account_identity va uk_fund_account_version: unique/validated=true.
- fk_campaign_event va fk_campaign_event_scope: foreign key/validated=true.
- ck_donation_campaign, ck_donation_campaign_audit, ck_donation_campaign_open: CHECK/validated=true.
- Unvalidated public constraints0. Unique loser23505/known-name classification duoc exercise
  qua race insert DB that, khong chi Java pre-check.

Khong rerun46 opt-in SQL/7 backup-restore checks01B trong01C; ket qua do la lich su o
[bao cao01B](donation-01b-implementation-report.md), khong dem thanh luot moi.
Cluster01C da pg_ctl fast stop sau MavenPG xong; listener15439=0, postmaster.pid khong con,
startup helper da ket thuc. Khong restart/kill backend IntelliJ hoac DB nguoi dung.

## Files va safety gate

24 main files01C moi trong module/donation:

- controller: DonationConfigurationController.
- dto/request: FundAccountRequest, CampaignRequest, CampaignCommandRequest, DonationListRequest.
- dto/response: FundAccountResponse, DonationCampaignResponse.
- model/mapper: CampaignValues, DonationConfigurationMapper.
- repository: FundAccountRepository, FundAccountIdentityRepository, FundAccountVersionRepository,
  DonationCampaignRepository, DonationCampaignReadRepository, DonationCampaignReadRepositoryImpl.
- service/impl: FundAccountService, DonationCampaignService, FundAccountServiceImpl,
  DonationCampaignServiceImpl.
- support: DonationJsonInput, DonationAuthorization, DonationConfigurationLocks,
  DonationConstraintViolation; exception: DonationExceptionHandler.

DonationException01B them invalidReference/versionConflict/unsupportedMediaType;
ba test class tren, contract01C/bao cao nay va memory.md. Khong refactor module khac;
Donation.java/Event constraint classifier/schema README va01A/B dirty work co truoc duoc giu nguyen.

Source test la git archive HEAD + overlay src/POM vao TEMP checkout rieng;
**573 inputs khop byte hashes573/573** voi workspace, khong copy .env/research/live target.
Java17.0.16/Maven3.9.9; khong clean/build target IntelliJ.
Static42 main Donation +3 test01C:45 files explicit imports/whitespace/conflict markers PASS.
V1 SHA2569ED9335A674ED9F684F5F0F6792BE395ED76A745252F51D8A55F86A6B9B0BFD2,
V2 F9E62843D339CDF60966FEFD9B1BA67DFFFF963E3021098152D5B226522CAB07 va
legacy Event V1 snapshot28547AAB7FC6CECA5FF29516479DA1B0D1D2E71F2ECF74636D93E296D5F47E40
giu nguyen so voi truoc01C. Khong config/POM/ERD/migration moi hoac DB rollout.

Git branch/HEAD khong doi, staged0,5 tracked modified (memory +4 file01B co truoc);
Donation/docs/tests/V2 moi van untracked. research/ van untracked/tracked0/staged0,
khong duoc copy vao build hay commit. Khong SMS/mail/Goong/storage/bank provider that.

Evidence TEMP: `%TEMP%\vietlineage-donation01c-3e1aca1f` gom source, cac log failed/reproduction,
h2-final.log/100 XML, pg-final.log/105 XML, h2-asia-final.log/2 XML va pg-stop.log.
Tat ca Maven/exec test sessions da ket thuc; khong owned PostgreSQL test process con chay.

## Chua nghiem thu va viec tiep theo

72 acceptance01A van **PLANNED** o scope nghiep vu tai chinh tron luong; test01C ho tro mot
phan cac gate config/ACL/lifecycle, khong bulk-mark72 PASS. MockMvc khong thay standalonecurl.

- 01D: bank source/reference identity policy; claim/private proof/review/issue/correction,
  refund request-bound reservation va tung completed partial/full transfer, donor consent/history,
  canonical idempotency va schema duoc review rieng. Release refund state/retention van can chot.
- 01E: financial races, membership/intake/reference integration, privacy/security audit.
- 01F: standalonecurl/register/verify/login, upgrade/backup/restore va storage release gate.
- Event hidden/hold dang chan normal PATCH/detach/commands lay reference guard.01C chua co
  override financial-history/redaction; minimal own ledger va free-text/retention privacy con01D.
- Bank source la opaque exact token, khong catalog/reference ngan hang da nghiemthu.
  Holder declaration khong bank verification, so ghi nhan khong bank balance.
- V2 chua apply DB dang dung; startup postgres tu source moi co the migrate.
  Can inventory/backup/restore review va yeu cau rollout rieng, khong tu restart/deploy.
- Donation financial API/curl, real receiving account/bank/provider/notification/private storage,
  production/IntelliJ runtime va FE **NOT TESTED trong01C**. Truoc tien that can nguoi phu trach,
  quy che/SLA/retention va nghiem thu, khong suy tu build xanh ra he thong tai chinh hoan tat.
