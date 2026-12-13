# 10 — Notification: nhắc lịch sự kiện & hộp thư

> Cập nhật 2026-12-13: FE mới dùng hộp thư cá nhân chung `GET /api/v1/notifications/inbox` và `POST /api/v1/notifications/inbox/{id}/read` cho sự kiện, đóng góp, kế nhiệm. Xem [hợp đồng hộp thư chung](../personal-notifications.md). Các endpoint nhắc lịch dưới đây vẫn được giữ để tương thích.

> Nguồn: `EventNotificationController`, `ReminderRuleController`; `EventNotificationServiceImpl`, `ReminderRuleServiceImpl`, repository; DTO/enum.
> Ngày: 2026-10-19.

## Tổng quan

**7 endpoint**: 4 cho preference/inbox cá nhân + 3 cho reminder rule của event.

- Hiện **chỉ hỗ trợ kênh `IN_APP`**. Gửi `EMAIL`/`PUSH`/`SMS` → 400 `UNSUPPORTED_NOTIFICATION_CHANNEL`.
- Reminder rule chỉ owner clan tạo/sửa; quy tắc chạy nền sinh notification cho owner + member `ACTIVE` của clan.
- Hộp thư chỉ trả reminder `SENT` của event `PUBLISHED` mà user còn quyền đọc.

## Enum

`NotificationChannel`: `IN_APP`, `EMAIL`, `PUSH`, `SMS` (chỉ `IN_APP` dùng được)
`NotificationStatus`: `PENDING`, `SENT`, `FAILED`, `READ`
`EventType`: `MEMORIAL`, `CLAN_MEETING`, `CLAN_ACTIVITY`, `OTHER`

---

## 1. GET /api/v1/notifications/preferences: Preference của tôi

- Trả preference cho **tất cả** `EventType` với channel `IN_APP`; chưa cấu hình → `enabled=true`.
- Xác thực/quyền: Có — JWT.
- Query params: không được gửi.
- Response thành công: **HTTP 200**, `ApiResponse<List<NotificationPreferenceResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": [
    { "eventType": "MEMORIAL", "channel": "IN_APP", "enabled": true },
    { "eventType": "CLAN_MEETING", "channel": "IN_APP", "enabled": false },
    { "eventType": "CLAN_ACTIVITY", "channel": "IN_APP", "enabled": true },
    { "eventType": "OTHER", "channel": "IN_APP", "enabled": true }
  ],
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400 (query lạ); 401.

---

## 2. PUT /api/v1/notifications/preferences/{eventType}: Cập nhật preference

- Upsert preference cho 1 loại event; body **chính xác 2 field**.
- Xác thực/quyền: Có — JWT; user phải `ACTIVE`.
- Path params: `eventType` (enum `EventType`).
- Query params: không được gửi.
- Request body:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `channel` | string | Có | phải là `"IN_APP"` |
| `enabled` | boolean | Có | `true`/`false` |

```json
{ "channel": "IN_APP", "enabled": false }
```

- Response thành công: **HTTP 200**, `ApiResponse<NotificationPreferenceResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_NOTIFICATION_REQUEST` | Body thiếu/thừa field, sai kiểu |
| 400 | `UNSUPPORTED_NOTIFICATION_CHANNEL` | `channel` khác `IN_APP` |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT hoặc tài khoản không `ACTIVE` |

---

## 3. GET /api/v1/notifications: Hộp thư nhắc lịch

- Danh sách notification reminder user đã nhận (`j.status='SENT'`, `n.user_id=user`), event `PUBLISHED`, clan còn owner và user là owner/member `ACTIVE`.
- Lọc thêm: member liên quan (nếu có) chưa xóa định danh/archive; non-owner chỉ thấy member `MEMBERS_ONLY`; location `PUBLIC`/`MEMBERS_ONLY`.
- Xác thực/quyền: Có — JWT.
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `page` | int | Không | `0` | ≥0; `page*size` ≤ `Integer.MAX_VALUE` |
| `size` | int | Không | `20` | 1–100 |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<EventNotificationResponse>>`, sort `createdAt DESC`, `id DESC`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 1700,
        "eventId": 300,
        "title": "Event reminder",
        "status": "SENT",
        "createdAt": "2026-11-14T07:30:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400 `INVALID_EVENT_REQUEST` (query sai — dùng chung parser event); 401.
- Lưu ý: `title` hiện **luôn là chuỗi cố định** `"Event reminder"`, không phải tên event; FE phải gọi API event để lấy tên.

---

## 4. POST /api/v1/notifications/{notificationId}/read: Đánh dấu đã đọc

- Chỉ đánh dấu được notification hiển thị với caller (cùng điều kiện hộp thư); status → `READ`.
- Xác thực/quyền: Có — JWT; user `ACTIVE`.
- Path params: `notificationId` (Long >0).
- Query params: không được gửi. Body: **không được gửi**.
- Response thành công: **HTTP 204 No Content**.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_NOTIFICATION_REQUEST` | ID ≤0; có body/query lạ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT/không `ACTIVE` |
| 404 | `NOTIFICATION_NOT_FOUND` | Không tồn tại/không còn hiển thị với caller |

---

## 5. GET /api/v1/clans/{clanId}/events/{eventId}/notification-rules: Danh sách rule

- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId`, `eventId` (Long).
- Query params: không được gửi.
- Response thành công: **HTTP 200**, `ApiResponse<List<ReminderRuleResponse>>`, sắp xếp `id ASC`:

```json
{
  "status": 200,
  "message": "Success",
  "data": [
    {
      "id": 1800,
      "eventId": 300,
      "name": "Nhắc trước 1 ngày",
      "triggerBeforeMinutes": 1440,
      "channel": "IN_APP",
      "enabled": true,
      "version": 0
    }
  ],
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400; 401; 403 (`ACCESS_DENIED`); 404 (clan/event không tồn tại).

---

## 6. POST /api/v1/clans/{clanId}/events/{eventId}/notification-rules: Tạo rule

- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId`, `eventId` (Long).
- Query params: không được gửi.
- Request body **chính xác 5 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `name` | string | Có | 1–255 sau trim; không ký tự điều khiển |
| `triggerBeforeMinutes` | number | Có | số nguyên 0–43.200 (tối đa 30 ngày) |
| `channel` | string | Có | `"IN_APP"` |
| `enabled` | boolean | Có | |
| `expectedEventVersion` | number | Có | ≥0; khớp version event hiện tại |

```json
{
  "name": "Nhắc trước 1 ngày",
  "triggerBeforeMinutes": 1440,
  "channel": "IN_APP",
  "enabled": true,
  "expectedEventVersion": 3
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<ReminderRuleResponse>` với `body.status=201`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_NOTIFICATION_REQUEST` | Body sai/field lạ/sai kiểu/minutes >43200 |
| 400 | `UNSUPPORTED_NOTIFICATION_CHANNEL` | Không phải `IN_APP` |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/event không tồn tại |
| 409 | `EVENT_VERSION_CONFLICT` | Version event không khớp |
| 409 | `EVENT_STATE_CONFLICT` | Event `CANCELLED` |
| 409 | `EVENT_PRIVACY_HOLD` | Member của event đang privacy hold |

- Lưu ý: rule chỉ thực sự có tác dụng khi event được `PUBLISHED`; tạo rule cho DRAFT vẫn được.

---

## 7. PUT /api/v1/clans/{clanId}/events/{eventId}/notification-rules/{ruleId}: Cập nhật rule

- PUT thay thế toàn bộ name/minutes/enabled; cần cả event version và rule version.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId`, `eventId`, `ruleId` (Long).
- Query params: không được gửi.
- Request body **chính xác 6 field** (thêm `expectedVersion` so với create):

```json
{
  "name": "Nhắc trước 2 ngày",
  "triggerBeforeMinutes": 2880,
  "channel": "IN_APP",
  "enabled": true,
  "expectedEventVersion": 3,
  "expectedVersion": 0
}
```

- Response thành công: **HTTP 200**, `ApiResponse<ReminderRuleResponse>`, `version` tăng.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_NOTIFICATION_REQUEST` | Body sai/field lạ/sai kiểu |
| 400 | `UNSUPPORTED_NOTIFICATION_CHANNEL` | Không phải `IN_APP` |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `NOTIFICATION_NOT_FOUND` | Rule không thuộc event |
| 404 | `RESOURCE_NOT_FOUND` | Clan/event không tồn tại |
| 409 | `NOTIFICATION_RULE_VERSION_CONFLICT` | `expectedVersion` rule không khớp |
| 409 | `EVENT_VERSION_CONFLICT` | `expectedEventVersion` không khớp |
| 409 | `EVENT_STATE_CONFLICT` | Event `CANCELLED` |

- Lưu ý: không có endpoint xóa rule; muốn tắt dùng `enabled=false`. Sửa rule không đổi `expectedEventVersion` của event (event không bị bump version).

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` `Notification` (bảng `notifications`) và `EventReminderJob` là 2 khái niệm; inbox trả `notification.id`, còn endpoint read nhận `notificationId` và map qua job. FE chỉ cần dùng id từ inbox.
- `[CẦN XÁC NHẬN]` Không có API danh sách notification đã đọc/chưa đọc riêng; `status` chỉ `SENT`/`READ` trong inbox.
- `[CẦN XÁC NHẬN]` Gửi email/push/sms chưa hỗ trợ; nếu UI có toggle các kênh này cần ẩn hoặc disable.
