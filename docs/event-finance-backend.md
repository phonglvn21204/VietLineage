# Kế hoạch, thu tiền mặt, chi tiêu và quyết toán sự kiện

> **Migration sau hợp nhất Git 15/11/2026:** mặc định dùng legacy V23/fresh V19; lịch sử local đã áp V20/fresh V17 vẫn giữ nguyên trong profile `postgres-donation-local`. Xem [hai lịch sử migration](git-sync-2026-11-15.md). Đợt hợp nhất code không tự áp ba migration tiếp theo vào DB local.

## Phạm vi triển khai

Hợp đồng BE ngày 14/11/2026. Kết quả kiểm chứng và giới hạn triển khai ở cuối tài liệu; không suy kiểm thử mock thành xác nhận chi tiền hoặc upload cloud thật.

- Domain mới `module/eventfinance`, liên kết Event/Clan và tổng hợp các Donation ngân hàng hiện có. Cash contribution có chứng từ riêng, không tạo DonationBankTransaction giả hoặc yêu cầu tài khoản ngân hàng.
- Owner hiện tại quản lý kế hoạch, ghi nhận/duyệt thu tiền mặt và khoản chi. Chưa cấp quyền tài chính mới cho toàn bộ CLAN_ADMINISTRATOR.
- Thành viên ACTIVE xem kế hoạch đã duyệt và báo cáo tổng hợp của sự kiện được công bố. Chỉ Owner xem danh sách đầy đủ người đóng/người ghi nhận và chứng từ chi; donor xem phiếu tiền mặt của chính mình. Không công khai URL/object key riêng tư hoặc dữ liệu ngân hàng.
- Trạng thái ngân hàng vẫn do IPN/polling SePay xác nhận; tiền mặt và chứng từ chi có nguồn OWNER_ATTESTED, không gọi đó là xác nhận ngân hàng hoặc lệnh chuyển tiền.

## Trình tự

1. Owner tạo kế hoạch cho sự kiện: mục đích, các hạng mục/công việc, người phụ trách, số lượng nguyên, đơn giá VND nguyên.
2. Duyệt cố định dự toán; mở đợt thu trên kế hoạch. Mở chiến dịch ngân hàng của một sự kiện có kế hoạch phải tham chiếu kế hoạch đã duyệt; bảo toàn dữ liệu/chiến dịch cũ chưa chuyển sang quy trình mới.
3. Thu qua SePay theo luồng hiện có. Phiếu tiền mặt có donor, collector, recorder, số phiếu duy nhất trong clan, ngày thực nhận; chờ minh chứng và xác nhận.
4. Khoản chi thuộc hạng mục dự toán: nháp, trình, duyệt, ghi nhận đã chi. Duyệt giữ tiền trong đúng nguồn BANK_TRANSFER/CASH, không cộng thực chi ngay.
5. Ghi nhận chi có minh chứng, ngày thực chi, người nhận và mã giao dịch/số phiếu. Không đặt lệnh chi tiền thật qua API này.
6. Hoàn tiền mặt và ghi nhận thu hồi chi dùng chứng từ mới, entry mới; không sửa/xóa entry cũ hoặc giảm tổng thu ban đầu.
7. Đóng thu, xử lý các khoản chờ/giữ tiền, đóng các chiến dịch liên quan rồi quyết toán. Snapshot quyết toán bất biến, lưu người chốt và thời điểm. Không coi đóng nhận đóng góp là đã chi xong.

## Dữ liệu và tính tiền

Kế hoạch, hạng mục dự toán, cash contribution, expense, proof upload, immutable financial entry, immutable command/idempotency.

- Tiền VND nguyên, giới hạn999999999999; số lượng1..1000000. Tổng dự toán tính ở BE, tối đa100 hạng mục/kế hoạch.
- Thu ngân hàng lấy từ donation `MVP_RECORDED` theo campaign.event, không lấy declaredAmount hoặc số dư API ngân hàng.
- Số còn lại = thu ngân hàng đã xác nhận + thu tiền mặt đã xác nhận - hoàn ngân hàng - hoàn tiền mặt - chi đã xác nhận + thu hồi chi + điều chuyển vào - điều chuyển ra.
- Khả dụng còn trừ reservation hoàn tiền và khoản chi đã duyệt chưa ghi nhận đã chi. Theo dõi riêng hai nguồn, không dùng tiền ngân hàng để chứng minh đang có tiền mặt.
- Không chi vượt dự toán hạng mục hoặc số tiền khả dụng. Cập nhật đồng thời phải khóa cùng clan; chặn approve refund/disposition ngân hàng làm vượt tiền đã giữ cho chi.
- Không edit/delete khoản đã xác nhận. Ghi nhận hoàn/thu hồi có proof riêng và giới hạn theo khoản gốc.
- Không sửa các migration đã áp dụng, không rollout database hiện tại khi chưa có yêu cầu triển khai riêng cho phần này.

## API và payload

Root: `/api/v1/clans/{clanId}/events/{eventId}/finance`. Mọi endpoint cần JWT. Response là `ApiResponse<T>`, list dùng `PageResponse<T>` với `page`0-based và `size`1..100. Tất cả response, kể cả401/lỗi, có no-store. Không nhận query/field lạ, JSON key lặp hoặc tiền dạng chuỗi/số thập phân.

Mọi mutation tài chính/kế hoạch cần `Idempotency-Key` (1..128 ký tự A-Z/a-z/0-9/._:-); cùng actor+key+digest trả acknowledgement cũ, body khác409. Body có `expectedVersion` của tài nguyên đang đổi, riêng tạo cash/expense dùng version kế hoạch; tạo plan không có version. Lấy lại GET detail sau acknowledgement nếu cần trạng thái mới nhất.

| HTTP | Path sau root | Quyền | Nội dung |
|---|---|---|---|
| POST | /plan | Owner | Tạo kế hoạch nháp |
| PUT | /plan | Owner | Thay toàn bộ dự toán nháp, tăng budgetRevision |
| GET | /plan | Owner/member ACTIVE | Kế hoạch và hạng mục; draft chỉ Owner |
| POST | /plan/actions | Owner | APPROVE, OPEN, CLOSE, SETTLE |
| PATCH | /plan/items/{itemId}/progress | Owner | TODO, IN_PROGRESS, DONE; dùng version hạng mục |
| POST | /cash-contributions | Owner | Nhập phiếu tiền mặt PENDING |
| GET | /cash-contributions | Owner | Danh sách phiếu trong kế hoạch |
| GET | /cash-contributions/me | Donor | Phiếu của chính mình, kể cả sau rời clan |
| GET | /cash-contributions/{cashId} | Donor/Owner | Chi tiết người đóng/thu/ghi nhận/xác nhận và proofIds |
| POST | /cash-contributions/{cashId}/actions | Owner | CONFIRM, REJECT, REFUND |
| POST | /expenses | Owner | Khoản chi DRAFT thuộc hạng mục |
| PUT | /expenses/{expenseId} | Owner | Sửa DRAFT/REJECTED, đưa về DRAFT |
| GET | /expenses | Owner/member ACTIVE | Owner xem hết; member chỉ APPROVED/PAID, ẩn dữ liệu trả tiền riêng |
| GET | /expenses/{expenseId} | Owner/member ACTIVE | Cùng chính sách list |
| POST | /expenses/{expenseId}/actions | Owner | SUBMIT, APPROVE, REJECT, CANCEL, RECORD_PAYMENT, RECORD_RETURN |
| GET | /report | Owner/member ACTIVE | Tổng hợp theo nguồn, dự toán/thực chi, số dư; SETTLED trả snapshot |
| GET | /contributions | Owner | List kết hợp BANK_DONATION/CASH_CONTRIBUTION và người ghi nhận |
| GET | /entries | Owner | Bút toán bất biến có proofId và actor |
| GET | /history | Owner | Tất cả command, người thực hiện, lý do và acknowledgement |
| POST | /proof-uploads | Owner | Vé upload gắn đúng target/purpose/version |
| POST | /proof-uploads/{ticketId}/finalize | Owner | Xác minh/niêm phong upload |
| GET | /proofs/{proofId}/download | Owner; donor chỉ proof cash của mình | Link attachment60giây |

Payload tạo plan:

```json
{
  "name": "Kế hoạch tổ chức giỗ họ",
  "purpose": "Dự trù trước khi kêu gọi",
  "environment": "SANDBOX",
  "items": [
    {"name": "Ăn uống", "quantity": 20, "unitCost": 100000, "assigneeId": 12},
    {"name": "Địa điểm", "quantity": 1, "unitCost": 500000}
  ]
}
```

Hạng mục còn có description tùy chọn. Công việc không tốn tiền dùng unitCost0; tổng kế hoạch phải dương. Không chỉnh dự toán đã duyệt trong phiên bản này. Tạo kế hoạch cho sự kiện đã có chiến dịch sẽ áp luồng kế hoạch cho những lần đăng ký mới: duyệt và mở kế hoạch trước khi nhận tiếp.

Action thông thường: `{"expectedVersion":0,"action":"APPROVE","reason":"Lý do"}`. CLOSE đòi đóng các chiến dịch OPEN trước. SETTLE đòi sự kiện đã đến thời điểm kết thúc, không còn cash PENDING, expense DRAFT/SUBMITTED/APPROVED, donation PENDING hoặc refund request còn chờ/giữ tiền. Không reopen quyết toán.

Cash create: `expectedVersion` của plan, `donorId`, `collectedById` (user ACTIVE trong clan hoặc Owner), `receiptNumber` duy nhất trong clan, `amount`, `receivedAt` dạng yyyy-MM-ddTHH:mm:ss giờ Việt Nam và `note`. Recorder tự lấy từ JWT; không nhận recorder/status từ client. Cash không tạo hàng trong donations/bank-transactions; dùng API cash/combined contributions để hiển thị đủ hai nguồn. Các API donation cũ vẫn dành cho khoản ngân hàng.

Expense create/update: `expectedVersion`, `budgetItemId`, `description`, `payee`, `method` CASH/BANK_TRANSFER, `amount`. Duyệt giữ tiền trong đúng nguồn. RECORD_PAYMENT yêu cầu proofId, reference, occurredAt; số tiền lấy từ khoản đã duyệt. REFUND tiền mặt và RECORD_RETURN khoản chi còn yêu cầu amount dương, không vượt khoản gốc sau những lần hoàn/thu hồi trước. Các thao tác này chỉ ghi sổ xác nhận bằng minh chứng Owner, không đặt lệnh chuyển tiền.

Proof reserve: `expectedVersion` của target, `purpose` CASH_RECEIPT/CASH_REFUND/EXPENSE_PAYMENT/EXPENSE_RETURN, đúng một cashContributionId hoặc expenseId, mime và sizeBytes. Không bắt buộc Idempotency-Key cho reserve/finalize. Response có proof metadata và upload URL/method/requiredHeaders; upload xong gọi finalize với expectedVersion của target. READY replay không copy lại; target đổi trong lúc S3 I/O thì không chấp nhận proof. Không lộ pending/sealed key trong DTO.

DonationResponse cũ bổ sung donorId, donorName, paymentMethod; history entry bổ sung actorId, actorName, source. Campaign response bổ sung financePlanId và financeBudgetRevision khi gắn kế hoạch. Member thường không có quyền xem sổ tất cả người đóng; chỉ Owner có combined list, member có own cash list và tổng hợp.

## Migration và vận hành

- Legacy mới V20__event_finance.sql; fresh V17__event_finance.sql byte-identical, fresh upgrade target17.
- Thêm7 bảng, finance_plan_required trên Event và binding dự toán trên campaign. Event lịch sử được giữ finance_plan_required=false; event mới mặc địnhtrue. Không sửa V1–V19 hoặc fresh1–16.
- Các write donation/reservation và expense khóa clan trước các hàng tài chính, giữ cùng mutex để không giữ tiền hoàn và chi trùng nhau. S3 I/O luôn ngoài financial transaction.
- PostgreSQL có check/composite FK, immutable guards, deferred đối chiếu cash/expense với entry, số tiền khả dụng và hạn mức hạng mục. Quyết toán cho phép ghi đúng một command chốt cuối, chặn thao tác tài chính tiếp theo.
- Quỹ đầu kỳ trong phiên bản này bằng0; điều chuyển giữa chiến dịch dùng sổ hiện có. Báo cáo là số ghi sổ, không phải số dư ngân hàng/cash thực tế. CASH của kế hoạch Sandbox cũng là dữ liệu thử nghiệm.

## Minh chứng

S3 private bucket riêng, bật rõ xác nhận bucket private. Pending PUT5phút, kiểm size/MIME/chữ ký file, conditional copy ETag sang sealed key không cấp PUT; download attachment60giây sau kiểm ACL. JPEG/PNG/WebP/PDF, tối đa5MiB.

Donation dùng adapter `DONATION_PROOF_PROVIDER=s3`; mặc định adapter unavailable giữ tương thích. Cấu hình server-only `STORAGE_PRIVATE_BUCKET`, `STORAGE_PRIVATE_BUCKET_CONFIRMED`, `STORAGE_ACCESS_KEY_ID`, `STORAGE_SECRET_ACCESS_KEY` theo application.yml (không ghi giá trị secret vào tài liệu). Không fallback bucket public.

Finalization không giữ financial transaction qua HTTP S3; claim lease bền vững, recheck Owner/version/target sau I/O. Một proof chỉ được tiêu thụ một lần, đúng plan/target/purpose.

## Kiểm chứng

- Storage phase: clean install2590/2590 PASS,6 test adapter mới; S3 client được mock, signer dùng credentials hư cấu/offline.
- Business phase: clean install2612/2612 PASS; API H2 trong Spring11cases, native PostgreSQL16.15 riêng15cases gồm cùng11API và4cases SQL guard/rollback/2 physical-connection races.
- HTTP thật H2 riêng18091:20 bước qua đăng ký/OTP mailbox hư cấu/login, tạo clan/event/plan, tính dự toán100000, duyệt/mở, nhập cash PENDING, tổng thu/số dư vẫn0, proof storage503, xác nhận thiếu proof409, own list/history và unauthorized401. Không mock HTTP response hoặc SQL sửa auth/tiền.
- PG lượt đầu13cases có1failure: trigger chặn cả command quyết toán cuối sau khi state SETTLED. Đã sửa cho phép đúng final settlement audit với unique guard; chạy lại13/13 rồi15/15 PASS. DB prototype giữ riêng dưới tên event_finance_native_first_failed, không sửa checksum/repair để che lỗi.
- Kiểm riêng error mapping H2/PostgreSQL phát hiện2fail/5cases: prefix constraint tên lạ bị coi là unique, H2 generated index bị trả500. Đã sửa nhận tên chính xác/schema/index suffix. Final clean install **2617/2617 PASS**,0fail/error/skip, BUILD SUCCESS;5 error-mapping cases PASS. Log target/eventfinance-final-clean-install.log, output target/eventfinance-final.
- Regression SePay trên PostgreSQL16 với V20:13/13 PASS (9refund,4receipt/provenance/concurrency). Native tổng selection15+13=28cases PASS; không gọi đó là full PostgreSQL suite. Fresh JAR final chạy profile bảo vệ postgres,postgres-fresh-upgrade:17migrations,7bảng mới, Hibernate validate và healthUP; mail health bị tắt riêng cho migration probe.
- Dump/restore fixture PG16 khớp12 chỉ số:20migration/28plans/23cash/21expenses/18entries/184commands/20proofs/thu1110000/hoàn20000/chi60000/thu hồi10000/16finance triggers. Không restore dữ liệu main vào cluster trust test. Evidence target/eventfinance-restore-probe.json.
- Local chưa có bucket private/credentials. User chọn “Chưa có, để cấu hình kho file sau”; chưa upload/download cloud thật hoặc xác nhận chi/thu tiền thật. Lần thử kéo image MinIO official từ Quay bị registry401, không đăng nhập hoặc dựng kho giả thay cho cloud. Giữ503 khi chưa cấu hình.
- Đã triển khai V20 vào DB local15433/vietlineage_test ngày14/11/2026 theo xác nhận “Áp V20 và chạy BE8080”. Backup custom trước triển khai: target/eventfinance-deploy-2026-11-14T13-23-05-008Z/before-v20.dump (574434 bytes, ACL riêng, TOC verified). BE8080 PID17764 chạy JAR final đã kiểm thử; runtime tại target/eventfinance-main-runtime.json.
- Kiểm tra sau triển khai: schema20 thành công, 7 bảng mới,22API OpenAPI, anonymous401/no-store, member login thật và đọc dữ liệu cũ. Giữ nguyên3donations/1refundrequest; donation SUCCESS20000đ và refund REQUESTED10000đ không đổi. Không ghi tiền/dự toán test vào main; kết quả tại target/eventfinance-main-verification.json. Kho file private vẫn chưa cấu hình theo lựa chọn user.
- Các helper HTTP/H2/mailbox/fresh probe và container PostgreSQL test đã dừng sau kiểm tra; dump/restore evidence giữ trong target. FE5173 HTTP200 và ngrok main giữ nguyên; chưa nối các màn EventFinance mới. Không đổi FE, không commit/push.
