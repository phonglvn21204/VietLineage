# 07 — Location: địa điểm của dòng họ

> Nguồn: `LocationController.java`, `LocationServiceImpl`, DTO/enum.
> Ngày: 2026-10-19.

## Tổng quan

**5 endpoint** CRUD địa điểm (nhà thờ họ, từ đường, nghĩa trang, di tích...) gắn với clan. Tất cả yêu cầu JWT.

Quyền xem (`LocationVisibility`):
- `PUBLIC`: mọi user đã đăng nhập.
- `MEMBERS_ONLY`: owner + clan member `ACTIVE`.
- `PRIVATE`: chỉ owner.
- Clan **legacy không có owner** (`owner_id=NULL`): mọi user chỉ thấy `PUBLIC`; không ai ghi được.

Quyền ghi (POST/PATCH/DELETE): **chỉ owner clan** được lưu trong DB.

## Enum

`AncestralLocationType`: `ANCESTRAL_HOUSE`, `CLAN_TEMPLE`, `CEMETERY`, `HISTORICAL_SITE`, `OTHER`
`LocationVisibility`: `PUBLIC`, `MEMBERS_ONLY`, `PRIVATE`

---

## 1. GET /api/v1/clans/{clanId}/locations: Danh sách địa điểm

- Xác thực/quyền: Có — JWT; theo visibility như tổng quan.
- Path params: `clanId` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `page` | int | Không | `0` | ≥0, sai → 400 `page must be >= 0` |
| `size` | int | Không | `20` | 1–100, sai → 400 `size must be between 1 and 100` |
| `type` | string | Không | — | phải đúng `AncestralLocationType`, sai → 400 `Invalid location type: ...` |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<LocationResponse>>`, sắp xếp `id DESC`.

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 20,
        "clanId": 10,
        "name": "Nhà thờ họ Nguyễn",
        "locationType": "CLAN_TEMPLE",
        "visibility": "MEMBERS_ONLY",
        "address": "Thôn Đông",
        "commune": "Xã Minh Khai",
        "district": "Huyện Vũ Thư",
        "province": "Thái Bình",
        "latitude": 20.438,
        "longitude": 106.512,
        "description": "Xây năm 1890",
        "createdAt": "2026-10-01T08:00:00",
        "updatedAt": "2026-10-10T09:30:00"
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

- Lỗi: 400; 401; 404 (clan không tồn tại).

---

## 2. GET /api/v1/clans/{clanId}/locations/{locationId}: Chi tiết địa điểm

- Xác thực/quyền: Có — JWT; theo visibility; không thấy → **404**.
- Path params: `clanId`, `locationId` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<LocationResponse>`.
- Lỗi: 401; 404.

---

## 3. POST /api/v1/clans/{clanId}/locations: Tạo địa điểm

- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId` (Long, bắt buộc).
- Request body: JSON allowlist (field lạ → 400 `Location field cannot be set: <field>`):

| Field | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-------|------|----------|----------|-----------|
| `name` | string | Có (thực tế) | — | sau trim 2–255 ký tự; null → 400 |
| `locationType` | string | Không | `OTHER` | đúng enum, sai → 400 |
| `visibility` | string | Không | `MEMBERS_ONLY` | đúng enum, sai → 400 |
| `address` | string? | Không | null | ≤255; trim; chuỗi rỗng → null |
| `commune` | string? | Không | null | ≤255; trim; rỗng → null |
| `district` | string? | Không | null | ≤255; trim; rỗng → null |
| `province` | string? | Không | null | ≤255; trim; rỗng → null |
| `latitude` | number? | Không | null | phải gửi cùng `longitude`; -90..90; finite |
| `longitude` | number? | Không | null | phải gửi cùng `latitude`; -180..180; finite |
| `description` | string? | Không | null | ≤255; trim; rỗng → null |

```json
{
  "name": "Nhà thờ họ Nguyễn",
  "locationType": "CLAN_TEMPLE",
  "visibility": "MEMBERS_ONLY",
  "address": "Thôn Đông",
  "commune": "Xã Minh Khai",
  "district": "Huyện Vũ Thư",
  "province": "Thái Bình",
  "latitude": 20.438,
  "longitude": 106.512,
  "description": "Xây năm 1890"
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<LocationResponse>` với `body.status=201`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Body rỗng/không phải object; field lạ; sai kiểu; name sai độ dài; enum sai; tọa độ lẻ/ngoài range |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner (`Only the verified clan owner may manage locations`) |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại |

---

## 4. PATCH /api/v1/clans/{clanId}/locations/{locationId}: Cập nhật địa điểm

- PATCH merge: field không gửi giữ nguyên; JSON `null` xóa giá trị **chỉ với field nullable**.
- Xác thực/quyền: Có — JWT; **owner clan** (kiểm tra trước khi tìm location).
- Path params: `clanId`, `locationId` (Long, bắt buộc).
- Request body: allowlist như mục 3, nhưng:
  - Body rỗng → 400 `Provide at least one field to update`.
  - `name`, `locationType`, `visibility` **không được null** (400).
  - `latitude`/`longitude`: kiểm tra trên **giá trị sau merge**; muốn xóa cả cặp phải gửi cả hai `null` cùng lúc; gửi lẻ một cái null trong khi cái kia còn giá trị → 400.
  - Text nullable gửi `""` → lưu null.
- Response thành công: **HTTP 200**, `ApiResponse<LocationResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Body rỗng/field lạ/sai kiểu; null field bắt buộc; tọa độ lẻ; range sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/location không tồn tại |

```json
{ "visibility": "PUBLIC", "province": "Thái Bình" }
```

---

## 5. DELETE /api/v1/clans/{clanId}/locations/{locationId}: Xóa địa điểm

- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `clanId`, `locationId` (Long, bắt buộc).
- Response thành công: **HTTP 204 No Content**.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/location không tồn tại |
| 409 | `LOCATION_IN_USE` | Có event tham chiếu địa điểm (kể cả race-condition FK) |

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` Không có `updatedBy`/`createdBy` trong response; audit ai sửa địa điểm không truy vết được qua API.
- `[CẦN XÁC NHẬN]` Location không có endpoint public cho guest; guest website không đọc được địa điểm dù `visibility=PUBLIC`.
