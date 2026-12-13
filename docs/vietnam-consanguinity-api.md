# Kiểm tra quan hệ và ghi nhận hôn phối lịch sử — BE / FE

## Phạm vi và nguồn quy tắc

Áp dụng Điều 3 khoản 17–18, Điều 5 khoản 2 điểm d của [Luật Hôn nhân và gia đình, VBHN 121/VBHN-VPQH (2025)](https://datafiles.chinhphu.vn/cpp/files/vbpq/2025/9/121-vbhn-vpqh.pdf). Kiểm tra dựa trên dữ kiện quan hệ đã xác nhận trong hệ thống, không thay thế xác nhận đủ mọi điều kiện kết hôn. Tuổi kết hôn, tự nguyện, năng lực hành vi và tình trạng hôn nhân pháp lý không thuộc bộ kiểm tra này; cảnh báo chồng lấn thời gian hôn phối hiện có vẫn giữ nguyên.

Cấm trực hệ sinh học không giới hạn ba đời; cấm họ hàng trong ba đời gồm anh chị em cùng/khác cha mẹ, cô/chú/bác/cậu/dì–cháu ruột và anh chị em họ có chung ông bà. Tính từ tổ tiên chung qua quan hệ cha/mẹ ruột, không dựa trên generationLevel, tên họ hoặc chi đang hiển thị.

ADOPTIVE xác định cha/mẹ nuôi–con nuôi, kể cả quan hệ đã kết thúc nhưng vẫn giữ dữ kiện ACCEPTED. Thông gia và cha dượng/mẹ kế chỉ kết luận cấm với tổ hợp cụ thể luật liệt kê khi có đủ quan hệ SPOUSE, cha/mẹ–con và giới tính: cha chồng–con dâu, mẹ vợ–con rể, cha dượng–con riêng của vợ, mẹ kế–con riêng của chồng. LEGAL, dữ kiện nuôi dưỡng cũ hoặc quan hệ qua PARTNER/thiếu giới tính cần đối chiếu, không tự suy là huyết thống sinh học.

## Chính sách ghi

| Thao tác | Hành vi |
| --- | --- |
| Tạo SPOUSE/PARTNER ACCEPTED, đổi cặp người/loại/episode, xác nhận PROPOSED hoặc khôi phục DISPUTED thành ACCEPTED, mở lại ACTIVE | Kiểm tra dưới khóa clan/cây; có bằng chứng cấm thì 409; cần đối chiếu hoặc vượt giới hạn kiểm tra thì 409 |
| Lưu quan hệ PROPOSED/DISPUTED | Cho lưu nếu shape và dữ kiện hợp lệ; owner nhận warnings; chưa đưa vào bằng chứng ACCEPTED |
| Sửa description, sourceNote, visibility của hôn phối đã ACCEPTED | Không coi là hôn phối mới; vẫn kiểm tra cấu trúc và trả cảnh báo hiện tại. Đổi nguồn của hồ sơ có xác nhận lịch sử cần owner xác nhận lại hoặc bỏ chế độ lịch sử |
| Thêm/sửa cha mẹ–con, lời khai tổ tiên/anh chị em | Kiểm tra chu trình, trùng, cha mẹ ruột và ngày tháng như cũ; cho sửa dữ kiện đúng, không tự xóa hôn phối đã tồn tại; owner nhận affectedPartnerships |
| Gỡ quan hệ qua status DISPUTED | Dữ kiện không còn được dùng như bằng chứng xác nhận; khôi phục ACCEPTED kiểm tra lại |
| Duyệt đề xuất | Tái sử dụng cùng luồng tạo/sửa trong transaction; lỗi kiểm tra rollback cả quyết định duyệt |
| Merge hồ sơ | Kiểm tra cấu trúc dự kiến và các hôn phối đổi đầu nối; preview có cảnh báo cho hôn phối trong cấu trúc dự kiến |

Các dữ kiện ACCEPTED trong toàn clan được kiểm tra khi ghi, kể cả hồ sơ lưu trữ/hạn chế; không phụ thuộc phạm vi FE đã tải. Response cho người không phải owner không tiết lộ lý do lịch sử hoặc cảnh báo suy từ dữ kiện riêng. Lỗi ghi chỉ có mã/lý do chung. Bộ duyệt tổ tiên giới hạn 40 bước và 10.000 nút; chạm giới hạn không được coi là đã kiểm tra an toàn.

## Tạo và cập nhật: giữ endpoint hiện có

- `POST /api/v1/family-trees/{treeId}/relationships`
- `PATCH /api/v1/family-trees/{treeId}/relationships/{relationshipId}`
- Các route theo clan và branch dùng cùng bộ invariant; trưởng chi giữ phạm vi quyền cũ.

Thêm trường tùy chọn `historicalRecordReason` (chuỗi không rỗng, tối đa 2.000 ký tự, chỉ áp dụng SPOUSE/PARTNER). Mặc định null: xử lý như ghi thông thường. Chỉ owner được xác nhận ngoại lệ lịch sử; trưởng chi gửi đề xuất để owner xét qua luồng hiện có. Không thêm quyền hệ thống.

Ví dụ ghi nhận sự kiện đã xảy ra, chưa biết ngày kết thúc:

```json
{
  "fromMemberId": 12,
  "toMemberId": 34,
  "relationshipType": "SPOUSE",
  "partnershipState": "ACTIVE",
  "sourceNote": "Gia phả giấy, trang 12; đã đối chiếu bản gốc",
  "historicalRecordReason": "Xác nhận đây là sự kiện đã xảy ra và cần giữ trong hồ sơ"
}
```

Không cần khai sai thành ENDED hoặc tạo ngày kết thúc. Chỉ ENDED/DIVORCED/WIDOWED/ANNULLED, kể cả có ngày quá khứ, **không** tạo ngoại lệ. Nếu biết ngày bắt đầu chắc chắn ở tương lai thì không được khai là lịch sử. Ngoại lệ không bỏ qua chu trình, quan hệ tự nối, cha mẹ trùng, lỗi ngày tháng, quyền truy cập hoặc version.

PATCH yêu cầu `expectedVersion`. Bỏ trống trường lịch sử giữ giá trị hiện tại khi sửa ghi chú. Đổi cặp người, loại, episode, status, mở lại ACTIVE hoặc đổi sourceNote không được âm thầm dùng lại xác nhận cũ: owner gửi rõ historicalRecordReason để xác nhận lại; nếu không, giá trị cũ bị bỏ và kiểm tra thông thường chạy lại. Gửi null là bỏ xác nhận lịch sử và kiểm tra lại. Branch PATCH không nhận trường này; owner dùng route cây/clan.

Nhật ký `ATTEST_HISTORY` ghi actor, quan hệ và version; `CLEAR_HISTORY` cho thao tác bỏ xác nhận tường minh. Không chép lý do hoặc tư liệu riêng vào log. Lý do hiện hành lưu trong quan hệ và chỉ trả cho owner.

## Response và xử lý FE

Response quan hệ bổ sung:

```json
{
  "historicalRecordReason": null,
  "warnings": ["PROHIBITED_THREE_GENERATIONS"],
  "affectedPartnerships": [
    {"relationshipId": 91, "status": "PROHIBITED_THREE_GENERATIONS"}
  ],
  "affectedPartnershipsTruncated": false
}
```

- `warnings` có trong GET chi tiết, GET danh sách và response ghi của owner; tính theo dữ liệu hiện tại, không lưu một cờ có thể lỗi thời.
- `affectedPartnerships`: ở response chi tiết/tạo/sửa quan hệ không phải hôn phối, rà các hôn phối của hai đầu nối và hậu duệ liên quan trong cấu trúc hiện tại. Đây là danh sách cần xem xét, có thể gồm cảnh báo đã tồn tại; không phải chỉ các cảnh báo mới phát sinh. Tối đa 100 kết quả, phạm vi hậu duệ tối đa 10.000 nút. Khi truncated=true, FE hướng owner tới danh sách quan hệ để rà tiếp.
- Người không phải owner nhận historicalRecordReason=null, warnings và affectedPartnerships rỗng. Không coi thiếu cảnh báo ở response này là đã kiểm tra hợp pháp.
- Sau sửa huyết thống/merge/import, FE tải lại dữ liệu quan hệ để cập nhật cảnh báo, không giữ kết luận theo graphVersion cũ.
- Lịch sử được lưu thành công vẫn hiển thị cảnh báo; không diễn giải thành đã được pháp luật công nhận.

| HTTP / mã lỗi | FE hiển thị |
| --- | --- |
| 409 CONSANGUINITY_PROHIBITED | Không thể xác nhận hôn phối mới theo các quan hệ đã ghi nhận |
| 409 CONSANGUINITY_REVIEW_REQUIRED | Cần đối chiếu quan hệ gia đình trước khi xác nhận |
| 409 CONSANGUINITY_CHECK_INCOMPLETE | Chưa kiểm tra hết phạm vi dữ liệu, cần owner xem xét |
| 409 VERSION_CONFLICT | Tải lại bản ghi rồi kiểm tra lại |
| 403 ACCESS_DENIED | Không có quyền xác nhận lịch sử hoặc thay đổi phạm vi này |
| 400 BAD_REQUEST | Payload/dữ kiện lịch sử không hợp lệ |

## Tra cứu trước khi lưu

`GET /api/v1/family-trees/{treeId}/consanguinity?fromMemberId=12&toMemberId=34&includeArchived=false`

Hai người khác nhau, cùng cây và người gọi được đọc. includeArchived=true chỉ owner. API chỉ thấy graph theo ACL; quyền ghi kiểm tra toàn clan nên kết quả tra cứu chưa xác định không bảo đảm lệnh ghi sẽ thành công. Không gửi query ngoài allowlist.

```json
{
  "treeId": 7,
  "graphVersion": 14,
  "fromMemberId": 12,
  "toMemberId": 34,
  "status": "PROHIBITED_THREE_GENERATIONS",
  "commonAncestorId": 1,
  "fromPath": [12, 5, 1],
  "toPath": [34, 6, 1],
  "limitReached": false
}
```

Status: PROHIBITED_DIRECT_BLOOD, PROHIBITED_THREE_GENERATIONS, PROHIBITED_ADOPTIVE_PARENT, PROHIBITED_IN_LAW, PROHIBITED_STEP_PARENT; REVIEW_REQUIRED_ASSERTION, REVIEW_REQUIRED_PARENTAGE, REVIEW_REQUIRED_AFFINITY; UNDETERMINED. Các trường hợp không có đường huyết thống trả commonAncestorId=null và path chỉ chứa hai đầu riêng biệt, không dựng đường tổ tiên giả. UNDETERMINED nghĩa là chưa tìm được bằng chứng cấm trong phạm vi đọc, **không phải được phép kết hôn**. limitReached=true báo phạm vi kiểm tra bị giới hạn.

## Excel, nhập cây/chi và merge

Excel V1 thêm cột cuối tùy chọn historicalRecordReason; file V1 cũ vẫn đọc được. Preview kiểm tra toàn bộ quan hệ dự kiến; ngoại lệ lịch sử xuất hiện trong warnings bằng HISTORICAL_PARTNERSHIP_ATTESTATION_REQUIRED:<fromKey>:<toKey>. Owner confirm đúng file/hash/version là xác nhận các dòng lịch sử đó; execute kiểm tra lại và ghi ATTEST_HISTORY. Không tự đổi bản ghi thông thường thành lịch sử.

Nhập cây/chi giữ chặn trong preview và kiểm lại khi execute. projection.relationships bổ sung historicalRecord và requiresPartnershipReview. Xác nhận của hai owner gắn với hash có các trường này; execute chỉ owner đích. Bản ghi nguồn đã được owner xác nhận lịch sử được giữ dấu vết, lý do riêng không sao chép sang đích: dùng ghi chú tham chiếu yêu cầu nhập và ID nguồn. Owner đích xác nhận lại qua kế hoạch nhập; ghi ATTEST_HISTORY tại đích.

Merge preview bổ sung chuỗi PARTNERSHIP_REVIEW:<relationshipId>:<status> trong warnings. Hôn phối đổi đầu nối được kiểm tra như thay đổi quan hệ; hôn phối giữ nguyên nhưng lộ thêm huyết thống tiếp tục được giữ và cảnh báo. Khôi phục hồ sơ lưu trữ không tự xác lập hôn phối mới vì quan hệ ACCEPTED vẫn tồn tại; khôi phục một quan hệ từ DISPUTED thành ACCEPTED phải qua PATCH và kiểm tra mới.

## Migration và triển khai

Thêm historical_record_reason nullable cùng constraint áp dụng cho hôn phối; không suy diễn/backfill ngoại lệ cho dữ liệu cũ. Migration V51 cho canonical/committee/local-donation, V47 cho fresh-upgrades, V48 cho local-donation-fresh-upgrades. Cập nhật target profile tương ứng. Giữ nguyên migration đã apply, không repair/đổi lịch sử DB để chuyển lineage. Deploy BE/migration trước khi FE gửi trường mới.
