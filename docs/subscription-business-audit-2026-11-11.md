# Rà soát nghiệp vụ Subscription — 11/11/2026

Phạm vi: source backend và frontend hiện tại, gồm catalog/admin, checkout VNPay sandbox, callback IPN, kỳ hiệu lực, quota cây/hồ sơ/phục hồi ảnh, đổi chủ dòng họ và giao diện bán gói. Backend HEAD tại lúc kiểm tra: `cc80755`, có thay đổi chưa commit của các phiên khác. Không sửa source ứng dụng, cấu hình hay DB đang dùng; báo cáo này không phải nghiệm thu production.

## Kết luận

Luồng mua và gia hạn cùng gói trong sandbox đã có. Chưa đầy đủ để bán thật: thiếu xử lý kết thúc đối soát tiền và quota AI chưa rõ kết quả, quản lý đơn chờ sau chuyển chủ, thông tin quyền lợi AI trên trang bán gói, lịch sử theo dòng họ/kỳ gia hạn và thông báo. Một số hạn chế là quyết định MVP đã ghi trong tài liệu, không phải lỗi triển khai trái hợp đồng.

## Các vấn đề cần ưu tiên

### 1. P1 — Yêu cầu ảnh UNKNOWN có thể chặn cả kỳ gia hạn mới

- `RestorationProcessingServiceImpl.java:49,190,218`: UNKNOWN nằm trong nhóm IN_FLIGHT. Worker chặn mọi job tiếp theo của cùng clan khi còn một job thuộc nhóm này giữ quota RESERVED; điều kiện không giới hạn theo kỳ Subscription.
- Tái hiện trên H2 với provider/storage giả: job kỳ A timeout → UNKNOWN; kết thúc kỳ A, cấp kỳ B có 2 lượt; job mới kỳ B được nhận và giữ 1 lượt nhưng worker không dispatch, vẫn PENDING. Reconcile job cũ không có kết quả lưu sẵn vẫn giữ UNKNOWN.
- `RestorationAdminController` chỉ có GET danh sách và usage; không có nghiệp vụ kết luận UNKNOWN, bồi hoàn lượt hay đóng việc đối soát.
- Cần luồng xử lý có quyền, bằng chứng, version và nhật ký: xác nhận có kết quả/đã tiêu lượt, hoặc xác nhận không có kết quả/hoàn lượt rồi giải phóng hàng chờ. Không tự gọi lại provider khi kết quả lần trước chưa rõ.
- Nếu giữ nguyên: khách có thể đã gia hạn và còn quota nhưng không phục hồi thêm ảnh được.

### 2. P1 — Đối soát thanh toán chưa có điểm kết thúc

- `SubscriptionServiceImpl.java:283,323`: IPN thành công cho đơn đã CANCELLED/EXPIRED tạo receipt REVIEW nhưng `review()` chỉ đổi trạng thái đơn nếu trước đó PENDING. Đơn đã hủy vẫn trả CANCELLED cho khách.
- Tái hiện: tạo đơn → hủy → callback thành công có chữ ký kiểm thử → receipt REVIEW, không cấp kỳ, API người mua vẫn trả CANCELLED.
- Với đơn đang PENDING gặp lệch tiền, trạng thái chuyển PAYMENT_REVIEW. Tuy nhiên controller/service admin chỉ đọc đơn/receipt, chưa có thao tác quyết định cấp kỳ, ghi nhận hoàn tiền hoặc đóng đối soát. Chưa có cơ chế truy vấn nhà cung cấp để xử lý callback bị mất.
- Cần trạng thái đối soát được khách nhìn thấy; thao tác admin có version, lý do, bằng chứng giao dịch, chống xử lý lặp; quy tắc cấp kỳ/hoàn tiền; và quy trình đối chiếu giao dịch khi thiếu IPN.
- Nếu giữ nguyên: đã có tiền nhưng chưa có quyền lợi sẽ không được xử lý trọn vẹn qua ứng dụng. Việc hủy đơn nội bộ cũng không đồng nghĩa hủy giao dịch tại VNPay.

### 3. P1 — Đơn chờ không có người hủy được sau chuyển chủ

- `SubscriptionServiceImpl.java:182`: cancel yêu cầu đồng thời đúng buyer ban đầu và là owner hiện tại.
- Tái hiện: owner A tạo đơn PENDING, chuyển clan cho B. A hủy nhận 403; B hủy nhận 404; B tạo đơn khác nhận 409 vì clan vẫn có đơn PENDING.
- Cần quy tắc bàn giao: cho owner hiện tại quản lý đơn chờ thuộc clan qua endpoint có scope clan, hoặc xử lý rõ đơn chờ trong giao dịch chuyển chủ. Giữ nguyên buyer lịch sử và xử lý callback đến sau theo mục 2.
- Nếu giữ nguyên: chủ mới phải chờ đơn cũ hết hạn hoặc được thanh toán, không tự chọn lại gói ngay được.
- Đối chứng tích cực đã chạy: IPN cấp gói → chuyển chủ → owner mới đọc lại gói có đầy đủ thời gian và quota như trước; lịch sử API theo clan vẫn giữ đơn. **Gói đã trả tiền không mất khi đổi chủ.**

### 4. P2 — Trang bán gói không hiển thị quyền lợi phục hồi ảnh

- Backend `SubscriptionPlanResponse` trả `maxRetroRestorations`; `/subscription/usage` trả `retro` với quota theo kỳ.
- Frontend `backend-subscription/model.ts:14,39` chưa khai báo các trường này. `ApiSubscriptionPage.tsx:105` và phần so sánh/xác nhận mua chỉ hiện cây và hồ sơ.
- Trang phục hồi ảnh riêng đã có usage và câu mỗi mode dùng 1 lượt; điểm thiếu nằm ở bước so sánh và mua gói.
- Cần hiển thị đủ quota AI/kỳ, đã dùng/đang giữ/còn lại, thời điểm reset, và snapshot quyền lợi trong đơn. Nếu không, khách không thấy một quyền lợi chính trước khi trả tiền.

### 5. P2 — Lịch sử giao diện chưa theo dòng họ, chỉ có 20 đơn cá nhân

- `backend-subscription/queries.ts:45` chỉ gọi `orders(0)`; repository đặt size=20. `ApiSubscriptionPage.tsx:414` lọc clan sau khi lấy trang đầu của mọi đơn cá nhân. Không có tải trang tiếp theo.
- Chủ mới không thấy đơn do chủ cũ tạo. Người quản lý nhiều clan có thể không thấy đơn của clan đang mở nếu đơn đó nằm ngoài 20 đơn cá nhân gần nhất; việc nhận diện đơn khi quay lại từ VNPay cũng dùng danh sách này.
- Backend đã có GET `/clans/{clanId}/subscription-orders`; frontend chưa dùng.
- Cần tách lịch sử cá nhân và lịch sử clan, phân trang thực, và tra trực tiếp đơn quay về thay vì phụ thuộc trang đầu. Quyền tiếp tục/hủy đơn cần đồng bộ mục 3.

### 6. P2 — Khách chưa xem được kỳ gia hạn đã trả trước

- Backend nối kỳ mới sau `endsAt` kỳ cuối. GET `/subscription` chỉ trả kỳ hiện tại; `SubscriptionOrderResponse` không chứa kỳ được cấp, ngày trả tiền hay snapshot quota/thời hạn/tên gói.
- Ví dụ đang dùng đến 30/11, mua thêm 30 ngày: kỳ mới bắt đầu 30/11 nhưng thẻ gói hiện tại vẫn hiện hạn 30/11. Lịch sử chỉ báo PAID và hạn thanh toán. Trang quay về còn báo chung rằng gói đã kích hoạt.
- Admin có dữ liệu kỳ qua order detail/clan subscription, nhưng khách chưa có view tương ứng. Tên gói trong lịch sử frontend còn lấy theo catalog hiện tại thay vì tên snapshot.
- Cần trả và hiển thị kỳ hiện tại, các kỳ đã mua sắp tới, tổng ngày đã trả đến, snapshot điều khoản của từng đơn; phân biệt thanh toán đã nhận với kỳ đã bắt đầu.

## Nghiệp vụ chưa triển khai hoặc cần chốt rõ

7. **Thông báo gói/quota:** chưa có thông báo Subscription khi thanh toán được ghi nhận, cần đối soát, gần hết kỳ, gần hết hoặc hết quota. Luồng notification hiện có không tự đảm nhiệm các sự kiện này. Cần ngưỡng, người nhận theo owner hiện tại và chống thông báo trùng.

8. **Nâng/hạ gói và mua thêm lượt:** source hiện cố ý chỉ cho gia hạn cùng mã gói khi còn kỳ chưa hết; gói khác bị từ chối. Chưa có nâng cấp ngay, quy đổi phần còn lại, đổi gói vào kỳ sau hoặc mua thêm quota AI. Ví dụ dùng hết 5 lượt ở ngày thứ 3: mua gia hạn cùng gói chỉ cấp quota cho kỳ sau, không bổ sung lượt dùng ngay. Đây là hạn chế sản phẩm cần hiển thị rõ; không phải lỗi trừ quota.

9. **Catalog bán thật và mức FREE:** tài liệu giá ngày 11/11 là đề xuất, không phải catalog đã áp dụng. Seed source chỉ có SANDBOX_30D 12.000 VND; provisioning FREE mặc định 100 cây/100.000 hồ sơ. Báo cáo không đọc DB đang chạy để kết luận giá thật trong DB. Cần chốt giá, thời hạn, quota, chính sách chuyển tiếp trước khi hạ FREE; admin đã có preview ảnh hưởng và xác nhận giảm hạn mức.

10. **Định nghĩa member/quota:** MAX_MEMBERS hiện đếm mọi hồ sơ gia phả của toàn clan, gồm hồ sơ còn lưu sau archive/merge; không phải số tài khoản tham gia và không phải hạn mức riêng mỗi cây. Restoration đếm lượt theo kỳ trả phí, mỗi mode 1 lượt, không cộng dồn quota giữa kỳ. Cần ghi rõ trên trang bán hàng. Nếu muốn thu theo tài khoản sử dụng, chưa có nghiệp vụ giới hạn đó.

11. **Thời hạn checkout và thanh toán thật:** backend cho cấu hình TTL 5–15 phút nhưng UI ghi cố định 15 phút. Cần hiển thị thời hạn server. Gateway hiện cố định URL sandbox, chưa có cấu hình merchant production/tích hợp query-refund/biên nhận hoàn tiền; không thể chỉ bật một cờ để coi như nghiệm thu thanh toán thật.

## Những phần đã có

- Owner hiện tại tạo đơn; client chỉ gửi mã gói/version, không tự đặt giá.
- Idempotency, một đơn PENDING mỗi clan, snapshot giá/quyền lợi/settings, phiên bản catalog.
- Chữ ký IPN HMAC-SHA512; quay về từ VNPay không tự cấp gói; callback lặp không cấp kỳ lần hai; rollback nếu ghi audit thất bại.
- Gia hạn nối kỳ cùng gói; hết kỳ trở về FREE và giữ dữ liệu, chặn thêm khi đạt quota.
- Quota cây/hồ sơ được kiểm tra tại writer dưới khóa; quota ảnh có RESERVED/CONSUMED/RELEASED và gắn kỳ cụ thể; lỗi chắc chắn/hủy trước dispatch hoàn lượt.
- Admin sửa catalog/cấu hình có version, lịch sử revision, preview giảm FREE; các đơn cũ giữ snapshot.
- Chuyển chủ giữ gói đã thanh toán và lịch sử theo clan, có đối chứng riêng trong lượt rà soát này.

## Bằng chứng kiểm tra

- **44/44 backend tests PASS**, 0 failure/error/skip: SubscriptionIntegrationTest 11, SubscriptionAdminWriteFlowIntegrationTest 8, VnpayGatewayTest 2, RestorationIntegrationTest 11, ClanOwnershipTransferIntegrationTest 5, PlatformAdminEndpointsIntegrationTest 7. Chạy `mvn test` chọn đúng nhóm, không chạy toàn bộ `clean install` trong phiên chỉ rà soát này.
- **4 tình huống bổ sung đã kiểm chứng trên bản sao TEMP**: gói đã thanh toán còn nguyên sau chuyển chủ; đơn chờ không ai hủy được sau chuyển chủ; thanh toán thành công sau hủy chỉ xuất hiện ở receipt REVIEW; job UNKNOWN chặn kỳ gia hạn mới. Ba probe Subscription PASS ở lượt đầu; probe Restoration ban đầu lỗi cách đổi stub Mockito, sửa fixture TEMP rồi chạy lại 1/1 PASS. Đây là probe xác nhận hành vi hiện tại, không phải bằng chứng các lỗi đã được sửa.
- **15/15 frontend unit tests PASS** trong adapter Subscription/Restoration.
- **6/6 browser tests PASS** của `backend-subscription.spec.ts`, Chromium, API giả lập: hiển thị gói/usage, cổng thanh toán đóng, kiểm URL chuyển trang, quay lại chờ trạng thái server, đăng nhập lại sau redirect, đúng clan và quyền member.
- 93 file production Subscription/Restoration của bản sao kiểm thử được đối chiếu SHA256 với workspace: **0 khác biệt**. Chỉ thêm probe test trong TEMP, không thay production code.
- Chưa kiểm PostgreSQL native, callback VNPay thật, giao dịch tiền thật, ảnh Gemini thật, race nhiều JVM hoặc dữ liệu triển khai. Các kết quả H2/API giả lập không thay những nghiệm thu đó. Những phản ánh PostgreSQL trong handoff cũ chưa được tái kiểm ở lượt này.

## Thứ tự xử lý đề xuất

1. Hoàn thiện đối soát thanh toán và xử lý UNKNOWN của phục hồi ảnh, có nhật ký và kiểm thử chống xử lý lặp.
2. Hoàn thiện quản lý đơn khi chuyển chủ, lịch sử theo clan/phân trang và kỳ gia hạn.
3. Hiển thị quyền lợi AI, snapshot điều khoản, TTL và bổ sung thông báo.
4. Chốt chính sách giá/FREE/đổi gói/mua thêm lượt; nghiệm thu PostgreSQL và cổng thanh toán trước bán thật.
