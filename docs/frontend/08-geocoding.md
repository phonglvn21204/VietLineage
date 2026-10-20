# 08 — Geocoding: proxy Goong Maps

> Nguồn: `GoongMapsController.java`, `GoongMapsServiceImpl`, `GoongRateLimiter`, DTO.
> Ngày: 2026-10-19.

## Tổng quan

**4 endpoint** proxy sang Goong Maps v2 để autocomplete/geocode phục vụ form địa chỉ. Tất cả yêu cầu JWT; API key Goong nằm ở server (env `GOONG_REST_API_KEY`), không bao giờ trả về client.

- Rate limit **theo từng JVM** (không distributed): mặc định **20 request/phút/user** và **100 request/phút/toàn hệ thống**, cấu hình qua `GOONG_PROXY_PER_USER_PER_MINUTE`, `GOONG_PROXY_GLOBAL_PER_MINUTE`.
- Timeout Goong: connect 3 giây, read 5 giây.
- Khi Goong lỗi/không cấu hình: 503 `GOONG_UNAVAILABLE`/`GOONG_NOT_CONFIGURED`, message chung `Map lookup temporarily unavailable`.

## Response DTO

`GoongSuggestionResponse`: `placeId`, `description`, `mainText`, `secondaryText`, `commune`, `district`, `province` (field nào Goong không trả → `null`).

`GoongPlaceResponse`: `placeId`, `name`, `formattedAddress`, `commune`, `district`, `province`, `latitude`, `longitude`.

---

## 1. GET /api/v1/maps/places/autocomplete: Gợi ý địa chỉ

- Xác thực/quyền: Có — JWT.
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `input` | string | Có | — | sau trim 2–120 ký tự; không chứa `\r`/`\n` |
| `latitude` | string số | Không | — | phải gửi cùng `longitude`; -90..90; finite |
| `longitude` | string số | Không | — | phải gửi cùng `latitude`; -180..180; finite |
| `limit` | string số | Không | `5` | 1–10 |

- Response thành công: **HTTP 200**, `ApiResponse<List<GoongSuggestionResponse>>`; Goong `ZERO_RESULTS` → mảng rỗng.

```json
{
  "status": 200,
  "message": "Success",
  "data": [
    {
      "placeId": "abc123",
      "description": "Nhà thờ họ Nguyễn, Vũ Thư, Thái Bình",
      "mainText": "Nhà thờ họ Nguyễn",
      "secondaryText": "Vũ Thư, Thái Bình",
      "commune": "Xã Minh Khai",
      "district": "Huyện Vũ Thư",
      "province": "Thái Bình"
    }
  ],
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | `input` thiếu/ngắn/quá dài/có xuống dòng; `limit` sai; chỉ gửi 1 trong 2 tọa độ; tọa độ sai/ngoài range |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 429 | `GOONG_RATE_LIMIT` | Vượt 20/phút/user hoặc 100/phút/toàn hệ thống |
| 503 | `GOONG_NOT_CONFIGURED` | Chưa set `GOONG_REST_API_KEY` |
| 503 | `GOONG_UNAVAILABLE` | Goong timeout/lỗi/response sai schema |

- Lưu ý: `placeId` có thể chứa `/`, `=`, `+` — luôn URL-encode khi truyền lại.

---

## 2. GET /api/v1/maps/places/detail: Chi tiết địa điểm theo placeId

- Xác thực/quyền: Có — JWT.
- Query params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `placeId` | string | Có | sau trim 1–1024 ký tự; không chứa `\r`/`\n` |

- Response thành công: **HTTP 200**, `ApiResponse<GoongPlaceResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "placeId": "abc123",
    "name": "Nhà thờ họ Nguyễn",
    "formattedAddress": "Thôn Đông, Minh Khai, Vũ Thư, Thái Bình",
    "commune": "Xã Minh Khai",
    "district": "Huyện Vũ Thư",
    "province": "Thái Bình",
    "latitude": 20.438,
    "longitude": 106.512
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | `placeId` thiếu/rỗng/quá 1024/có xuống dòng |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 404 | `RESOURCE_NOT_FOUND` | Goong trả `ZERO_RESULTS`/`NOT_FOUND` (`Goong place not found`) |
| 429 | `GOONG_RATE_LIMIT` | Vượt rate limit |
| 503 | `GOONG_NOT_CONFIGURED` / `GOONG_UNAVAILABLE` | Chưa cấu hình/provider lỗi |

---

## 3. GET /api/v1/maps/geocode: Địa chỉ → tọa độ

- Xác thực/quyền: Có — JWT.
- Query params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `address` | string | Có | sau trim 2–255 ký tự; không chứa `\r`/`\n` |

- Response thành công: **HTTP 200**, `ApiResponse<List<GoongPlaceResponse>>`; tối đa **5** kết quả; không có → mảng rỗng.
- Lỗi: 400 (address sai); 401; 429; 503 (`GOONG_NOT_CONFIGURED`/`GOONG_UNAVAILABLE`).

---

## 4. GET /api/v1/maps/reverse-geocode: Tọa độ → địa chỉ

- Xác thực/quyền: Có — JWT.
- Query params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `latitude` | string số | Có | -90..90; finite |
| `longitude` | string số | Có | -180..180; finite |

- Response thành công: **HTTP 200**, `ApiResponse<List<GoongPlaceResponse>>`; tối đa **5** kết quả.
- Lỗi: 400 (thiếu/sai tọa độ); 401; 429; 503.

---

## Ghi chú tích hợp FE

- Luôn debounce autocomplete (≥300ms) vì mỗi keystroke gọi API đều tính vào rate limit 20/phút/user.
- `limit` autocomplete là **string** trong query (`?limit=5`), không phải số JSON.
- Tọa độ gửi dạng chuỗi thập phân (`"20.438"`), dấu `.`; không gửi `NaN`/`Infinity`.
- Kết quả geocode có thể trả `placeId=null`/`name=null` nếu Goong thiếu field; FE cần fallback hiển thị.
- `[CẦN XÁC NHẬN]` Rate limit 20/100 là mặc định trong code; production có thể override bằng env — cần backend xác nhận giá trị deploy thực tế.
