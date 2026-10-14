# DONATION-01C - API tai khoan nhan va campaign

Ngay: 11/10/2026. Ke thua [contract nghiep vu 01A](donation-01a-business-api-contract.md)
va [foundation 01B](donation-01b-model-schema-plan.md).

01C chi quan ly cau hinh. Khong co claim, huong dan chuyen khoan, QR, bank verification,
chung tu, doi soat, refund, allocation, summary tien hoac Donation notification.
Khong goi provider. Khong sua V1/V2, config, ERD hoac ap migration len DB hien tai.

## Routes

Prefix `/api/v1/clans/{clanId}`; JWT ACCESS/User ACTIVE. Owner la persisted `clan.owner_id`.
Membership/LEADER/CO_LEADER/receiver khong cap quyen ghi. Owner khong can membership.

| Method | Path | Quyen | HTTP thanh cong |
|---|---|---|---|
| POST | `/fund-accounts` | Owner | 201 |
| GET | `/fund-accounts` | Owner | 200/page |
| PATCH | `/fund-accounts/{id}` | Owner | 200 |
| POST | `/donation-campaigns` | Owner | 201/DRAFT |
| GET | `/donation-campaigns` | Owner/ACTIVE member | 200/page |
| GET | `/donation-campaigns/{id}` | Owner/ACTIVE member | 200 |
| PATCH | `/donation-campaigns/{id}` | Owner | 200 |
| POST | `/donation-campaigns/{id}/open` | Owner | 200 |
| POST | `/donation-campaigns/{id}/close` | Owner | 200 |
| POST | `/donation-campaigns/{id}/cancel` | Owner | 200 |

Khong them DELETE hoac endpoint quan tri/public bank lookup. Write bi cam tra403 truoc lookup
resource; read campaign hidden/missing/cross-clan tra404. List fund account khong mo cho member.
Response/error cua controller `Cache-Control: no-store`, status envelope khop HTTP.
401 do JWT filter hien co; khong thay SecurityConfig.

## Tai khoan nhan

Create:

```json
{"bankSource":"SYNTHETIC-BANK","accountNumber":"000012345","holderName":"Synthetic holder","enabled":false}
```

- Bank source/account number bat buoc, string exact1..64, khong trim/coerce, giu leading zero.
  Day la identity opaque theo foundation, **khong la catalog ngan hang da nghiem thu**.
- Holder bat buoc, trim1..255. Enabled optional boolean, mac dinhfalse; version server0.
- Identity bank/source bat bien. Doi dich tien phai tao FundAccount moi; khong PATCH identity/clan/creator.
- PATCH allowlist `expectedVersion`, `holderName`, `enabled`; it nhat mot field thay doi.
  ExpectedVersion integer0..Long.MAX_VALUE. Omission giu gia tri; holder null/blank va enabled null bi400.
- Moi PATCH hop le, ke ca cung gia tri, tang version mot lan va append snapshot moi voi configVersion do.
  Snapshot cu giu nguyen holder/actor/time, campaign cu khong bi retarget.
- Response owner gom id/clanId/version/enabled/snapshotId/bankSource/accountNumber/holderName/createdAt
  va `verificationBasis=OWNER_DECLARED_NOT_BANK_VERIFIED`. Khong tra User/credential.
- Cung exact identity co the duoc reuse qua config/clan. Race tao identity moi trenPG16:
  unique `uk_fund_account_identity`/SQLSTATE23505 tra409, rollback toan transaction thua;
  client co the retry de reuse identity da commit. Khong query tiep trong TX da abort.
  Khong tu goi day la idempotency create fund (khong co Idempotency-Key trong01C).

## Campaign

Create toi thieu `{"name":"Synthetic draft"}`. Status DRAFT/version0/currencyVND server-set.
Fields allowlist:

| Field | Quy tac |
|---|---|
| name | Required create, trim1..255, PATCH null/blank bi400 |
| purpose / cancellationRules | Optional DRAFT, trim1..2000; null clear |
| supportContact | Optional DRAFT, trim1..500; null clear chiDRAFT |
| eventId | Optional/null, positive integralLong, Event cungclan/owner-readable/nohold |
| fundAccountId | Optional/null, positive integralLong cungclan |
| expectedFundAccountVersion | Bat buoc khi chon fundAccountId khacnull, exact nonnegativeLong; khong gui rieng |
| currency | Optional nhung neu gui phai stringVND, khongnull |
| targetAmount | Optional/null, JSON integer duong; softgoal, khong cap12chu so cua motDonation |
| opensAt / closesAt | Optional/nullDRAFT; ISO `yyyy-MM-dd'T'HH:mm:ss`, nam0001..9999, khongoffset/fraction |

PATCH them `expectedVersion`, it nhat mot field khac; merge candidate va validate toan bo truoc ghi.
Closes khacnull can opens va closes>opens. Omission khac explicitnull.
Khong nhan status/actor/audit/clanId/snapshotId/confirmed amounts.

Commands open/close: `{"expectedVersion":0}`; cancel them `reason` required trim1..2000.

- Lifecycle DRAFT->OPEN->CLOSED, DRAFT/OPEN/CLOSED->CANCELLED; khong reopen/same-state retry.
- OPEN can purpose/rules/support/opens va snapshot thuoc account enabled, configVersion van current.
  Snapshot stale phai duoc owner chon lai trenDRAFT; khong tu retarget.
- Event neu co phaiPUBLISHED va shareable theo member visibility, cungclan, nohold/noerased.
  DRAFT/CANCELLED Event khong duocOPEN; private member/location khong duocOPEN ke caowner.
- OPEN co the duoc cong bo truoc opensAt; windownhan van `[opensAt,closesAt)` o01D.
  Closes da qua khong duocOPEN. Thoi diem command lay Instant chuyen UTC+7 ro rang,
  khong doc timezone mac dinhJVM; opened/closed/cancelled actor/time server-set.
- SauOPEN freeze name/purpose/rules/Event/account/currency/target/window/openedaudit;
  PATCH supportContact duoc oOPEN/CLOSED, khong duocCANCELLED. Khong bypass consent bangPATCH.
- CLOSE/CANCEL chi doi campaign/audit, khong tao bank/refund/disposition records hoac xoa ledger.
- Account disable/holder update khong sua snapshot campaign. Chan huong dan/claim moi khi
  account/Event/window khong du dieu kien se duoc wired/recheck trong01D;01C chua co intake API.

## Read, privacy va paging

- DRAFT chiowner; OPEN/CLOSED/CANCELLED memberACTIVE doc khi Event/reference van readable.
- Event bi hold/erased thi campaign hidden voi caowner, khong lo EventID/text/count.
  Member khong doc qua EventDRAFT, restricted/archive/merged member, private location hoac cross-clan.
  EventCANCELLED co the duocdoc (giong EventAPI) nhung khong duocnhan moi trong01D.
- Predicate SQL chung detail/content/count truocpaging; read REPEATABLE_READ.
- DTO campaign chi configuration/lifecycle: khong donor/ledger/so tai khoan/bank statement/User entity.
  Purpose/rules/support/cancelReason la text owner congbo, khong qua co che profile/User lookup.
- Page>=0,size1..100, bound offsetInteger.MAX_VALUE; sort fixed createdAtDESC,idDESC.
  Campaign list themfilterstatusenum; fundlist chi page/size. Duplicate/unknown/blank/coercion query400.
- Mutation/detail khong nhan query. JSON objectUTF8, duplicate field/trailingdocument/unknownfield
  bi400; body gioihan16384characters. Khong thay ObjectMapper chung.

## Transaction va loi

Sorted tree IDs -> sorted Event IDs -> sorted Location IDs -> sorted fund IDs -> Campaign.
Scalar ID query truoc lock/hydration, refresh row sau lock, recheck reference IDs/version.
Fund snapshot append atomic voi FundAccount version. Campaign validate/resolve candidate truoc mutate.
H2 khong thayPG16 cho race/FK/trigger. Known identityunique+23505 moi409;
unknown FK/check/SQLSTATE/error sanitize500, khong echo SQL/PII. Optimistic conflict409.

Privacyhold chan normal PATCH/detach va commands can lockreference;01C khong co privileged
financial-history/redaction override. Minimal own ledger khi Event hidden va retention/free-text
privacy handling thuoc01D/releasegate, khong tuyenbo financeerasure da xong.

## Gate con lai

01D bank source/reference policy, claim/proof/owner review/refund-request reservation/tung completed
transfer/issue/correction/donor consent/financial history va migration lienquan. 01E races finance,
membership/intake/reference integration va permission audit. 01F standalonecurl/register/login,
upgradebanrestore va storage gate. Tai khoan nhan that/SLA/phaply/retention/SMTP/cloud/FE chua nghiemthu.
Ketqua da chay ghi trong [bao cao01C](donation-01c-implementation-report.md), khong suy tucontract raPASS.
