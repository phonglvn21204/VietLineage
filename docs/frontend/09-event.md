# 09 — Event: sự kiện dòng họ, giỗ & media

> Nguồn: `EventController`, `AnniversaryController`, `EventMediaController`; `EventServiceImpl`, `AnniversaryServiceImpl`, `EventMediaServiceImpl`; support/DTO/enum.
> Ngày: 2026-10-19; bổ sung phân công 2026-11-17.

## Tổng quan

**16 endpoint**: 8 sự kiện (gồm danh sách tài khoản phụ trách) + 2 giỗ (anniversary) + 6 media. Tất cả yêu cầu JWT.

- Đọc: owner + clan member `ACTIVE` (clan legacy `owner_id=NULL` → **404** cho tất cả).
- Ghi: **chỉ owner clan**.
- Non-owner chỉ thấy event `PUBLISHED`/`CANCELLED` và member `MEMBERS_ONLY` chưa archive, location `PUBLIC`/`MEMBERS_ONLY`.
- Múi giờ nghiệp vụ cố định `Asia/Ho_Chi_Minh`; toàn bộ thời gian là **LocalDateTime không offset**, format bắt buộc `yyyy-MM-dd'T'HH:mm:ss`.

## Bổ sung 17/11/2026: Người phụ trách

GET /api/v1/clans/{clanId}/events/responsible-candidates (JWT + Owner) trả danh sách ACTIVE trong clan, gồm userId/fullName; page=0, size=20 mặc định, tối đa100. POST/PATCH sự kiện và anniversary generate nhận responsibleUserId tùy chọn; PATCH bỏ qua thì giữ, null thì bỏ phân công. Chi tiết trả responsibleUserId/responsibleName; organizerId vẫn là người tạo. Không thêm quyền cho người được giao và không đổi luồng donation. Xem [contract, migration và kiểm thử](../event-responsibility-2026-11-17.md).

## Enum

`EventType`: `MEMORIAL` (giỗ), `CLAN_MEETING`, `CLAN_ACTIVITY`, `OTHER`
`EventStatus`: `DRAFT`, `PUBLISHED`, `CANCELLED`

## Quy tắc trạng thái

```
DRAFT --publish--> PUBLISHED --cancel--> CANCELLED
DRAFT --delete--> (xóa)
PUBLISHED: sửa được, không xóa được
CANCELLED: không sửa được, chỉ đọc
```

---

## 1. POST /api/v1/clans/{clanId}/events: Tạo sự kiện (DRAFT)

- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId` (Long).
- Query params: không được gửi (kể cả rỗng `?x=`) → 400 `INVALID_EVENT_REQUEST`.
- Request body JSON allowlist (`name`, `description`, `type`, `startTime`, `endTime`, `relatedMemberId`, `locationId`, `responsibleUserId`), tối thiểu 1 field:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `name` | string | Có | không null; không ký tự điều khiển; sau trim 1–255, không toàn khoảng trắng |
| `description` | string? | Không | ≤5000; cho phép `\n\r\t`; trim; toàn khoảng trắng → null |
| `type` | string | Không | mặc định `OTHER`; phải đúng enum |
| `startTime` | string? | Không | `yyyy-MM-dd'T'HH:mm:ss`; năm 1–9999; **nano=0**; có thể null khi DRAFT |
| `endTime` | string? | Không | cùng format; nếu có phải **sau** `startTime` (start phải có) |
| `relatedMemberId` | number? | Không | >0; member cùng clan; không archived/merged/privacy hold |
| `locationId` | number? | Không | >0; location cùng clan |
| `responsibleUserId` | number? | Không | >0; User ACTIVE và Owner hoặc membership ACTIVE cùng clan; null bỏ phân công |

```json
{
  "name": "Giỗ cụ Nguyễn Văn A",
  "description": "Tổ chức tại từ đường",
  "type": "MEMORIAL",
  "startTime": "2026-11-15T07:30:00",
  "relatedMemberId": 500,
  "locationId": 20
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<EventResponse>` với `body.status=201`, `status="DRAFT"`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 300,
    "clanId": 10,
    "organizerId": 101,
    "name": "Giỗ cụ Nguyễn Văn A",
    "description": "Tổ chức tại từ đường",
    "type": "MEMORIAL",
    "status": "DRAFT",
    "startTime": "2026-11-15T07:30:00",
    "endTime": null,
    "relatedMemberId": 500,
    "relatedTreeId": 100,
    "locationId": 20,
    "version": 0,
    "createdAt": "2026-10-19T10:00:00",
    "updatedAt": "2026-10-19T10:00:00",
    "timeZone": "Asia/Ho_Chi_Minh"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_EVENT_REQUEST` | Body sai/field lạ/validation/format thời gian sai/end ≤ start |
| 400 | `INVALID_EVENT_REFERENCE` | Member/location không hợp lệ hoặc khác clan |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại |

- Lưu ý: `timeZone` là property bổ sung (getter) trong JSON response, không có field trong DTO.

---

## 2. GET /api/v1/clans/{clanId}/events: Danh sách sự kiện

- Xác thực/quyền: Có — JWT; đọc được clan.
- Path params: `clanId` (Long).
- Query params (chỉ các tên sau, mỗi tên đúng 1 giá trị, không blank):

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `page` | int | Không | `0` | ≥0; `page*size` ≤ `Integer.MAX_VALUE` |
| `size` | int | Không | `20` | 1–100 |
| `type` | `EventType` | Không | — | đúng enum |
| `status` | `EventStatus` | Không | — | đúng enum |
| `from` | datetime | Cặp đôi | — | `yyyy-MM-dd'T'HH:mm:ss`; phải gửi cùng `to`; `from < to` |
| `to` | datetime | Cặp đôi | — | như trên |

- Lọc thời gian: event giao khoảng `[from, to)` — event có `endTime` thì `start < to && end > from`; không có `endTime` thì `start >= from && start < to`.
- Sắp xếp: `startTime` null xuống cuối, sau đó `startTime ASC`, `id ASC`.
- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<EventSummaryResponse>>` (không có `description`).
- Lỗi: 400 `INVALID_EVENT_REQUEST`; 401; 404 (clan không đọc được).

---

## 3. GET /api/v1/clans/{clanId}/events/{eventId}: Chi tiết sự kiện

- Xác thực/quyền: Có — JWT; đọc được và event visible (non-owner: `PUBLISHED`/`CANCELLED`).
- Path params: `clanId`, `eventId` (Long; `eventId>0`).
- Query params: không được gửi.
- Response thành công: **HTTP 200**, `ApiResponse<EventResponse>`.
- Lỗi: 400; 401; 404.

---

## 4. PATCH /api/v1/clans/{clanId}/events/{eventId}: Sửa sự kiện

- PATCH merge; body phải có `expectedVersion` + ít nhất 1 field khác. Không sửa được event `CANCELLED` → 409.
- Nếu event `PUBLISHED`, mọi thay đổi phải giữ reference "shareable" (member `MEMBERS_ONLY` chưa archive; location `PUBLIC`/`MEMBERS_ONLY`); ngược lại 409 `EVENT_REFERENCE_NOT_SHAREABLE`.
- Gửi `relatedMemberId: null`/`locationId: null` để bỏ liên kết.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Request body:

| Field | Kiểu | Bắt buộc | Ghi chú |
|-------|------|----------|---------|
| `expectedVersion` | number | Có | ≥0 |
| `name`, `description`, `type`, `startTime`, `endTime`, `relatedMemberId`, `locationId` | — | Không | cùng ràng buộc mục 1; `null` hợp lệ với description/times/reference |

```json
{ "expectedVersion": 0, "startTime": "2026-11-15T08:00:00", "endTime": "2026-11-15T11:00:00" }
```

- Response thành công: **HTTP 200**, `ApiResponse<EventResponse>`, `version` tăng.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_EVENT_REQUEST` | Thiếu version/không có field đổi/validation |
| 400 | `INVALID_EVENT_REFERENCE` | Reference sai/khác clan |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/event không tồn tại |
| 409 | `EVENT_VERSION_CONFLICT` | Version không khớp |
| 409 | `EVENT_STATE_CONFLICT` | Event đã `CANCELLED` |
| 409 | `EVENT_REFERENCE_NOT_SHAREABLE` | Event `PUBLISHED` nhưng member/location bị restricted |
| 409 | `EVENT_PRIVACY_HOLD` | Member tham chiếu đang bị xóa định danh |

---

## 5. POST /api/v1/clans/{clanId}/events/{eventId}/publish: Công bố sự kiện

- Chỉ `DRAFT` → `PUBLISHED`; bắt buộc có `startTime`; member/location phải shareable.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Request body (`EventVersionRequest`): chỉ `expectedVersion` (số nguyên ≥0), không field khác.

```json
{ "expectedVersion": 0 }
```

- Response thành công: **HTTP 200**, `ApiResponse<EventResponse>` với `status="PUBLISHED"`.
- Lỗi: 400; 401; 403; 404; 409 `EVENT_VERSION_CONFLICT`, `EVENT_STATE_CONFLICT` (không phải DRAFT/thiếu startTime), `EVENT_REFERENCE_NOT_SHAREABLE`, `EVENT_PRIVACY_HOLD`.

---

## 6. POST /api/v1/clans/{clanId}/events/{eventId}/cancel: Hủy sự kiện

- Chỉ `PUBLISHED` → `CANCELLED`.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Request body: `{ "expectedVersion": 0 }`.
- Response thành công: **HTTP 200**, `ApiResponse<EventResponse>` với `status="CANCELLED"`.
- Lỗi: 400; 401; 403; 404; 409 `EVENT_VERSION_CONFLICT`, `EVENT_STATE_CONFLICT`.

---

## 7. DELETE /api/v1/clans/{clanId}/events/{eventId}: Xóa sự kiện DRAFT

- Chỉ xóa được `DRAFT`; nếu có donation, notification rule hoặc media → 409 `EVENT_IN_USE`.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Query params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `expectedVersion` | number | Có | chuỗi chỉ gồm chữ số (`"0"`, `"12"`) |

- Request body: **không được gửi** (kể cả `{}` → 400).
- Response thành công: **HTTP 204 No Content**.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_EVENT_REQUEST` | Thiếu/sai expectedVersion; có body |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/event không tồn tại |
| 409 | `EVENT_VERSION_CONFLICT` | Version không khớp |
| 409 | `EVENT_STATE_CONFLICT` | Event không phải `DRAFT` |
| 409 | `EVENT_IN_USE` | Còn dữ liệu phụ thuộc |

---

## 8. GET /api/v1/clans/{clanId}/members/{memberId}/anniversaries: Xem trước ngày giỗ

- **Owner clan** xem trước các ngày giỗ âm/dương của member trong năm.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId`, `memberId` (Long).
- Query params: duy nhất `year`, bắt buộc, đúng 4 chữ số, 1900–2098.
- Response thành công: **HTTP 200**, `ApiResponse<AnniversaryPreviewResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "memberId": 500,
    "year": 2027,
    "treeVersion": 42,
    "memberVersion": 3,
    "status": "READY",
    "reason": "READY",
    "occurrences": [
      { "solarDate": "2027-03-12", "leapMonth": false, "dayAdjusted": false }
    ]
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- `status`: `READY` hoặc `NOT_SCHEDULED`.
- `reason` có thể là: `READY`, `NO_OCCURRENCE`, `ALIVE_PROFILE_NOT_ELIGIBLE`, `EXACT_ANNIVERSARY_REQUIRED`, `RECURRING_DATE_REQUIRED`, `SOLAR_DATE_ABSENT`, `LUNAR_MONTH_KIND_REQUIRED`, `LEAP_POLICY_REQUIRED`, `DAY30_POLICY_REQUIRED`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_EVENT_REQUEST` | Thiếu/sai `year`; query lạ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/member không tồn tại hoặc khác clan |
| 400 | `INVALID_EVENT_REFERENCE` | Member archived/merged |
| 409 | `EVENT_PRIVACY_HOLD` | Member đang privacy hold |

- Lưu ý: member `ALIVE` → `NOT_SCHEDULED` + `ALIVE_PROFILE_NOT_ELIGIBLE` (không phải lỗi).

---

## 9. POST /api/v1/clans/{clanId}/members/{memberId}/anniversaries: Sinh sự kiện giỗ

- Tạo (hoặc tái sử dụng) event `MEMORIAL` cho từng occurrence của năm; idempotent theo `occurrenceKey` (`anniversary:{memberId}:{year}:{leapMonth}`).
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId`, `memberId` (Long).
- Request body (chính xác 5 field):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `year` | int | Có | 1900–2098 |
| `time` | string | Có | `HH:mm:ss` (24h, không nano) |
| `name` | string | Có | 1–255, không ký tự điều khiển |
| `expectedTreeVersion` | long | Có | ≥0; khớp version cây hiện tại |
| `expectedMemberVersion` | long | Có | ≥0; khớp version member |

```json
{ "year": 2027, "time": "07:30:00", "name": "Giỗ cụ Nguyễn Văn A", "expectedTreeVersion": 42, "expectedMemberVersion": 3 }
```

- Response thành công: **HTTP 200**, `ApiResponse<List<EventResponse>>` (danh sách event, có thể 1 hoặc 2 nếu lịch âm nhuận `BOTH`).
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_EVENT_REQUEST` | Body sai/field lạ/validation |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/member không tồn tại/khác clan |
| 409 | `EVENT_VERSION_CONFLICT` | Tree/member version không khớp |
| 409 | `EVENT_STATE_CONFLICT` | Preview không `READY`; slot bị trùng >1; event đã tồn tại nhưng khác name/time/type |
| 400 | `INVALID_EVENT_REFERENCE` | Member archived/merged |
| 409 | `EVENT_PRIVACY_HOLD` | Member privacy hold |

---

## Media sự kiện (6 endpoint)

Tất cả dưới `/api/v1/clans/{clanId}/events/{eventId}/media`. Media lưu private bucket; upload qua presigned URL, finalize để seal.

MIME cho phép: `image/jpeg`, `image/png`, `image/webp`, `image/gif`; kích thước 1–20 MB.

### 10. POST /uploads: Xin URL upload media

- Owner. Body `{contentType, fileSize, expectedVersion}` (đúng 3 field).
- Tạo ticket hiệu lực **5 phút**; trả presigned PUT (5 phút) + `uploadId`.
- Response **HTTP 201**, `ApiResponse<EventMediaUploadResponse>`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "uploadId": 1500,
    "eventVersion": 2,
    "file": {
      "url": "https://s3...presigned-put...",
      "httpMethod": "PUT",
      "expiresAt": "2026-10-19T10:05:00Z",
      "requiredHeaders": { "Content-Type": "image/jpeg" }
    }
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400 `INVALID_EVENT_REQUEST`; 401; 403; 404; 409 `EVENT_VERSION_CONFLICT`/`EVENT_STATE_CONFLICT`; 503 khi storage lỗi.

### 11. POST /uploads/{uploadId}/finalize: Xác nhận upload

- Owner; body `{expectedVersion}`. Ticket phải do chính caller tạo, chưa hết hạn, đúng event version.
- Seal file, tạo `MediaAsset` type `IMAGE`, gắn vào event.
- Response **HTTP 200**, `ApiResponse<EventMediaChangeResponse>`:

```json
{
  "status": 200,
  "data": {
    "eventVersion": 3,
    "media": { "id": 1600, "mediaType": "IMAGE", "mimeType": "image/jpeg", "fileSize": 102400, "createdAt": "2026-10-19T10:01:00" }
  },
  "message": "Success",
  "timestamp": "2026-10-19T10:01:00"
}
```

- Lỗi: 400; 401; 403; 404 (upload không thuộc caller/không tồn tại); 409 `EVENT_VERSION_CONFLICT`, `EVENT_STATE_CONFLICT` (hết hạn 5 phút, đang verify bởi request khác trong 90 giây), `EVENT_PRIVACY_HOLD`; 503 S3 lỗi.
- Gọi lại khi đã `VERIFIED`: trả media hiện có nếu vẫn còn gắn; nếu đã detach → 404.

### 12. GET: Danh sách media đã gắn

- Đọc được event; query chỉ `page`, `size` (mặc định 0/20; size 1–100).
- Chỉ trả ticket `VERIFIED` còn gắn với event, sort theo `asset.id`.
- Response **HTTP 200**, `ApiResponse<PageResponse<EventMediaResponse>>`.
- Lỗi: 400; 401; 404.

### 13. POST /{assetId}: Gắn media có sẵn vào event

- Owner; body `{expectedVersion}`. `assetId` là id `MediaAsset` (không phải uploadId), phải là ticket `VERIFIED` của cùng event.
- Idempotent nếu đã gắn; response **HTTP 200**, `ApiResponse<EventMediaChangeResponse>`.
- Lỗi: 400; 401; 403; 404; 409 `EVENT_VERSION_CONFLICT`/`EVENT_STATE_CONFLICT`/`EVENT_PRIVACY_HOLD`.

### 14. DELETE /{assetId}: Bỏ gắn media

- Owner; query `expectedVersion` (chuỗi số, bắt buộc); body không được gửi.
- Response **HTTP 204**.
- Lỗi: 400; 401; 403; 404; 409 version/state/privacy.

### 15. GET /{assetId}/download: Xin URL tải media

- Đọc được event; media phải `VERIFIED` và còn gắn.
- Response **HTTP 200**, `ApiResponse<PrivateMediaFileResponse>` (presigned GET hết hạn 60 giây, `requiredHeaders` rỗng).
- Lỗi: 401; 404; 409 `EVENT_PRIVACY_HOLD`; 503 S3.

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` Không có endpoint sửa thời gian của event `CANCELLED`; muốn khôi phục phải tạo mới.
- `[CẦN XÁC NHẬN]` Anniversary generate yêu cầu `expectedTreeVersion` nhưng response event không trả tree version; FE lấy từ API tree.
- `[CẦN XÁC NHẬN]` `EventMediaUpload` dùng `event_media_uploads`, không có endpoint dọn ticket hết hạn; file pending có thể tồn tại tới khi privacy purge.
- `[CẦN XÁC NHẬN]` Non-owner thấy được event `CANCELLED` (có thể gây nhầm lẫn UI); xác nhận nghiệp vụ.
