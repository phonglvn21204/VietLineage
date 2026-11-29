# Chia sẻ hồ sơ qua liên kết và QR

Đối chiếu source ngày 2026-11-27. Đây là bản giới thiệu do người có quyền chủ động chia sẻ, không phải bằng chứng xác minh danh tính hoặc quyền truy cập cây.

## Quyền và phạm vi

- Chủ dòng họ (`clan.owner`) có thể chia sẻ hồ sơ trong cây của dòng họ, kể cả người chưa có tài khoản. Chức danh hoặc role có tên quản trị không tự cấp quyền này.
- Người dùng có liên kết hồ sơ `CONFIRMED` và còn quyền đọc dòng họ có thể chia sẻ hồ sơ của mình.
- Mọi tài khoản đang hoạt động có thể tự chia sẻ tên/ảnh đại diện tài khoản ở `/users/me`, không cần liên kết gia phả.
- Hồ sơ gia phả phải có visibility `MEMBERS_ONLY`, không lưu trữ, không đang xóa danh tính, không hợp nhất và không phải người chưa rõ tên. Người quản lý chia sẻ người còn sống/chưa rõ tình trạng cần xác nhận đã được đồng ý.
- Người nhận link xem không cần đăng nhập; chỉ nhận các trường được chọn. Không trả ID người dùng/hồ sơ/cây, email, điện thoại, quan hệ hoặc ghi chú nội bộ.

## Endpoint

Prefix `/api/v1`; response dùng envelope `ApiResponse` hiện tại.

| Method | Path | Quyền |
|---|---|---|
| GET | `/family-trees/{treeId}/members/{memberId}/profile-share` | Owner hoặc chính người đã liên kết |
| POST | `/family-trees/{treeId}/members/{memberId}/profile-share` | Như trên; tạo/thay thế link |
| POST | `/family-trees/{treeId}/members/{memberId}/profile-share/revoke` | Như trên |
| GET | `/users/me/profile-share` | Chính tài khoản đang đăng nhập |
| POST | `/users/me/profile-share` | Chính tài khoản; tạo/thay thế link |
| POST | `/users/me/profile-share/revoke` | Chính tài khoản |
| GET | `/public/profiles/{token}` | Công khai |

Body tạo link hồ sơ gia phả:

```json
{
  "fields": ["fullName", "avatarUrl", "hometown"],
  "expiresAt": null,
  "expectedVersion": null,
  "expectedMemberVersion": 3,
  "consentConfirmed": true
}
```

`fields` không rỗng, không trùng. Hồ sơ gia phả cho phép `fullName`, `avatarUrl`, `gender`, `birthDate`, `deathDate`, `hometown`, `biography`. Tài khoản chỉ cho phép `fullName`, `avatarUrl` và không cần `expectedMemberVersion`. Không nhận `userId` từ client.

`expiresAt`: `null` hoặc bỏ qua là đến khi thu hồi; nếu có phải là thời điểm UTC tương lai trong 366 ngày. `expectedVersion` là version của cấu hình chia sẻ đang xem, `null` khi chưa có cấu hình. `expectedMemberVersion` là version hồ sơ hiện tại, bắt buộc khi chia sẻ hồ sơ gia phả.

Data trả về khi tạo:

```json
{
  "version": 0,
  "active": true,
  "fields": ["fullName", "avatarUrl", "hometown"],
  "expiresAt": null,
  "sharePath": "/shared/profiles/<token>"
}
```

Token 43 ký tự base64url từ 32 byte ngẫu nhiên; DB chỉ giữ SHA-256. `sharePath` chỉ trả khi vừa tạo/thay thế; GET cấu hình luôn trả `sharePath: null`. FE ghép origin website công khai (`VITE_APP_PUBLIC_URL` hoặc origin hiện tại) và tạo QR tại máy người dùng. Không gửi token đến dịch vụ QR bên ngoài hoặc lưu vào localStorage.

Thu hồi gửi `{"expectedVersion": 0}`; lấy version mới từ response. Mỗi đối tượng chỉ có một link hoạt động: tạo mới vô hiệu hóa link cũ. Không thể khôi phục token cũ từ GET cấu hình.

Data công khai có dạng `{"kind":"MEMBER","fields":{"fullName":"Tên đã chọn"}}` hoặc `kind: "USER"`. Ngày gia phả giữ calendar/precision/qualifier và phần ngày có cấu trúc, không có `rawText`. Avatar chỉ trả URL HTTP(S) không userinfo, query hoặc fragment; URL ảnh ký tạm thời bị bỏ qua.

## Hết hiệu lực và lỗi

- Link hết hiệu lực khi thu hồi, thay thế, hết hạn, tài khoản tạo bị khóa hoặc quyền quản lý/liên kết của người tạo không còn hợp lệ.
- Sửa hồ sơ gia phả làm link mất hiệu lực theo version; cần chủ động tạo lại. Khôi phục hồ sơ đã lưu trữ không tự làm sống lại link cũ. Tên/ảnh tài khoản độc lập được đọc từ dữ liệu hiện tại.
- Public trả cùng `404` cho token sai, không tồn tại, hết hạn hoặc không còn đủ quyền. Không tiết lộ lý do hay dữ liệu hồ sơ.
- `400`: payload sai/field không được phép; `401`: chưa đăng nhập; `403`: không có quyền quản lý; `409`: `VERSION_CONFLICT`, `PROFILE_NOT_SHAREABLE`, `PROFILE_SHARE_CONSENT_REQUIRED`. FE tải lại cấu hình sau xung đột, không tự phát hành lại link.
- Response chia sẻ, kể cả lỗi: `Cache-Control: no-store`, `Referrer-Policy: no-referrer`, `X-Robots-Tag: noindex, nofollow, noarchive`. Trang công khai không gọi endpoint riêng tư. FE kiểm tra lại khi focus và mỗi 30 giây; thu hồi chặn mọi lần đọc tiếp theo nhưng không xóa được bản sao người nhận đã lưu.

## Database và vận hành

Migration mới: V29 canonical/local-donation/committee-local; V25 fresh-upgrades; V26 local-donation-fresh-upgrades. Profile và guard đã nâng target tương ứng. Không sửa migration cũ. Khi triển khai phải chọn đúng lineage và kiểm tra target override trong môi trường; chưa apply vào DB đang chạy trong phiên này.

## Kiểm chứng

- Focused `clean install`: 127/127 pass, gồm chia sẻ, liên kết tài khoản, privacy và migration guards.
- PostgreSQL 17 riêng: 31/31 pass (26 API + 5 lineage migration), nâng từ phiên bản trước, kiểm constraint/cascade/replay. Không dùng DB người dùng.
- HTTP thật trên H2 riêng: đăng ký → xác thực OTP qua mail mock → đăng nhập → tự chia sẻ không cần clan → đọc anonymous → thu hồi; chạy cùng 26 case API.
- Full H2 lượt đã chạy: 2836 test, 2833 pass, 3 fail ở CommitteeLocalMigrationHistoryTest (1) và SubscriptionSePayIntegrationTest (2); cùng nhóm lỗi nền đã ghi trong memory. Không tuyên bố full suite xanh.
