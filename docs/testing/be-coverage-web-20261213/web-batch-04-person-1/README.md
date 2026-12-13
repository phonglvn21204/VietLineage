# Batch 04 — Người 1: gia phả, quyền riêng tư và tệp website

Nhánh: `codex/be-coverage-person-1`. Baseline đo riêng Batch 04: commit nullable-metadata fix **`ac340c48bcd73b0775e1dad27a53ea9853653728`**, được full H2 kiểm chứng tại `p1-nullable-full-h2-01`. Mốc tích lũy Người 1 là `p1-version-full-h2-01`, sau shared relationship fix `da3f0abb8d93b9f705594251113f4aafeace7fd1`; sáu nhánh của shared fix không được tính vào đóng góp Người 1.

## Hai commit sửa lỗi và baseline đo

Đã đọc AGENTS.md, toàn bộ nội dung memory.md (phân đoạn không mất nội dung; các dòng trùng byte được nhận diện riêng) và hồ sơ Batch 03. Lỗi timestamp trùng vẫn có tại `eaa797ae`: fixed-clock RED 9 ca / 7 failures. Commit shared fix sửa `saveNew()` để mỗi cây endpoint tăng version khi tạo quan hệ thành công, dùng force increment có điều kiện sau flush và dedupe cùng cây; giữ khóa clan/tree, transaction, audit và rollback. Focused **98/98** và fresh full **5.441/5.441** H2 PASS trước khi bắt đầu Batch 04. Xem `../relationship-version-fix/`.

Focused Batch 04 sau đó phát hiện NPE do unboxing metadata kích thước nullable trong PostMediaSupport. Theo ủy quyền riêng của người dùng, lỗi được tách thành commit production fix cùng **4** regression cases; focused **37/37** và fresh full **5.445/5.445** PASS trước lượt đo Batch 04 cuối. Các ca regression này thuộc baseline mới, không đếm lại trong 188 ca Batch 04.

Shared relationship fix thêm đúng 9 dòng và 6 nhánh JaCoCo, đưa mẫu số 28.276 LINE / 16.480 BRANCH lên **28.285 LINE / 16.486 BRANCH**. Nullable fix giữ hai mẫu số này; riêng INSTRUCTION đổi từ 176.569 thành 176.568. So với baseline nullable, Batch 04 giữ nguyên toàn bộ production bytes, POM, ngưỡng, exclusions và mọi mẫu số JaCoCo.

## Kết quả đã chạy

| Run | Testcase | XML | Failure / error / skip | Kết quả |
| --- | ---: | ---: | --- | --- |
| Shared relationship fix full H2 | 5.441 | 296 | 0 / 0 / 0 | PASS |
| Nullable fix focused | 37 | 3 | 0 / 0 / 0 | PASS |
| Nullable fix full H2 — baseline Batch 04 | 5.445 | 297 | 0 / 0 / 0 | PASS |
| Focused Batch 04, gồm các lớp cũ liên quan | 275 | 18 | 0 / 0 / 0 | PASS |
| Fresh full H2 Batch 04 | 5.633 | 305 | 0 / 0 / 0 | PASS |

Các lượt PASS trong bảng trên đều chạy `clean install`, exit 0 / BUILD SUCCESS, build/report/temp/JaCoCo riêng và source không đổi trong lượt chạy. Full giữ đủ **5.445** testcase baseline, thêm đúng **188** ca từ **70** phương thức trong **8** file. Focused gồm lớp cũ `BranchGraphContinuationIntegrationTest` với 11 ca, bên cạnh các lớp liên quan khác; tổng focused lấy từ selector và XML thực tế. Các lượt thử trước được ghi riêng trong `earlier-attempts.json`, không cộng vào số full hoặc gộp execution data.

| Counter | Baseline nullable | Sau Batch 04 | Covered tăng trong Batch 04 |
| --- | ---: | ---: | ---: |
| LINE | 26175/28285 = 92.540216% | 26226/28285 = 92.720523% | +51 |
| BRANCH | 13362/16486 = 81.050588% | 13488/16486 = 81.814873% | +126 |

### Các lớp ưu tiên: delta riêng Batch 04

| Lớp | Covered trước / tổng | Covered sau / tổng | Tăng | Còn thiếu |
| --- | ---: | ---: | ---: | ---: |
| `FamilyGraphServiceImpl` | 89/116 | 115/116 | +26 | 1 |
| `MemberPrivacyServiceImpl` | 78/104 | 100/104 | +22 | 4 |
| `FamilyAffinityCalculator` | 112/140 | 140/140 | +28 | 0 |
| `GuestWebsiteResourcesService` | 37/64 | 64/64 | +27 | 0 |
| `PostMediaSupport` | 104/130 | 126/130 | +22 | 4 |

Năm lớp ưu tiên tăng tổng cộng 125 nhánh; `KinshipAddressFormatter` tăng thêm 1 nhánh, tạo tổng Batch 04 là 126. Phần regression nullable riêng tăng 2 nhánh trong `PostMediaSupport` và 1 nhánh trong `WebsiteMediaUpload$WebsiteMediaUploadBuilder`.

`class-branch-deltas.csv` ghi tất cả lớp, gồm cả delta bằng 0 và delta âm nếu có, để đối chiếu với counter report. `nullable-regression-class-branch-deltas.csv` ghi đoạn shared fix → nullable baseline; `person1-cumulative-class-branch-deltas.csv` ghi tổng hai đoạn. Các CSV `be-missed-*` được sinh từ XML cuối lượt.

### Tiến độ Người 1

Mốc chung lịch sử `eaa797ae4dcbda78d98d812f3a8a968a7d839f3b` có **13.354/16.480 BRANCH = 81,031553%**, cần thêm 1.478 nhánh để đạt 90%; mục tiêu tích lũy Người 1 là khoảng **739**. Sau shared fix, toàn BE cần 14.838/16.486; sáu nhánh tăng của shared fix có credit Người 1 bằng **0**.

| Đoạn đo | Nhánh tăng trong phạm vi Người 1 | Nhánh ngoài phạm vi, không tính credit |
| --- | ---: | ---: |
| Regression nullable: shared fix → baseline mới | +3 | -1 |
| Batch 04: baseline mới → full cuối | +126 | +0 |
| Tích lũy Người 1 | **+129** | -1 |

Tích lũy đạt **17.46%** của 739, còn **610** nhánh. Số tăng toàn report ở đoạn regression nullable là +2; chỉ phần thuộc module Người 1 được cộng vào credit. Toàn BE hiện còn **1350** nhánh so với 90%. Đây là đo H2; coverage gate chưa chạy và chưa nghiệm thu 90% BRANCH.

| Lớp ưu tiên | Nullable regression | Batch 04 | Tích lũy |
| --- | ---: | ---: | ---: |
| `FamilyGraphServiceImpl` | +0 | +26 | +26 |
| `MemberPrivacyServiceImpl` | +0 | +22 | +22 |
| `FamilyAffinityCalculator` | +0 | +28 | +28 |
| `GuestWebsiteResourcesService` | +0 | +27 | +27 |
| `PostMediaSupport` | +2 | +22 | +24 |

## Nội dung test

| Lớp mới trong Batch 04 | Invocations |
| --- | ---: |
| `FamilyGraphSharingDecisionIntegrationTest` | 25 |
| `MemberPrivacyRedactionDecisionIntegrationTest` | 22 |
| `FamilyGraphReadBoundaryTest` | 15 |
| `FamilyAffinityDecisionBoundaryTest` | 31 |
| `GuestWebsiteResourceDecisionIntegrationTest` | 17 |
| `WebsitePostMediaDecisionIntegrationTest` | 14 |
| `GuestWebsiteResourcesDecisionBoundaryTest` | 24 |
| `PostMediaDecisionBoundaryTest` | 40 |

- **Đồ thị liên kết:** quyền chia sẻ vẫn giới hạn visibility dù caller sở hữu cây đích; kiểm ACL hiện tại, các trạng thái không còn chia sẻ được, loại node/cạnh và đường đi qua node ẩn; sibling-order đúng scope/visibility/ba endpoint; ngưỡng nguồn và kết quả không bị báo đầy đủ giả.
- **Quyền riêng tư:** lệnh bị từ chối trước hold giữ nguyên snapshot; manual hold có chủ đích được commit nhưng không xóa nhầm dữ liệu ngoại phạm vi; completion xóa tên/ngày/nguồn định danh, đề xuất/review, recovery payload cùng cây, consent và liên kết media. Chủ cây opt-in archived nhận tombstone đã redact; guest và reader không được xem hồ sơ riêng. Thay đổi request/member/owner giữa purge và finalization ngăn hoàn tất và giữ đúng trạng thái đã commit.
- **Thông gia:** nhãn hai chiều, thứ bậc, giới tính chưa biết, cùng giới, SPOUSE/PARTNER, vai trò cha/mẹ, nuôi/pháp lý và custom terms có proof theo member/relationship IDs; giới hạn lời giải và 5.000 trạng thái tìm kiếm được phân biệt.
- **Website/media:** tải đúng asset của đúng post, binding dòng họ/album hiện tại, thu hồi code/ẩn bài/private website, không trả URL gốc khi không ký được; alias/graph guest sau privacy; album chỉ đếm/ký ảnh. Lỗi sau delete+flush chứng minh rollback post/version/link/audit bằng JDBC và snapshot, rồi retry cùng version cũ thành công.

`requirements.md` và `requirements.json` map từng method/invocation vào oracle nghiệp vụ. Domain JSON đặt các ghi chú “chưa chạy”, failure và “rerun pending” cũ trong `designProvenance.historicalExecutionStatus`; `currentExecutionValidation` ghi PASS thực tế của focused/full cuối và count từng method. **Batch 04 không sửa fixture dùng chung, test/assertion cũ hoặc module Người 2.** Một điều chỉnh fixture chỉ nằm trong lớp graph mới: H2 URL riêng và Javadoc giải thích; chi tiết ở phần lịch sử chạy dưới đây và `classLocalFixtureChanges`. Dữ liệu Event dùng trong privacy là fixture cục bộ để kiểm scrub liên quan; không đổi fixture Event chung.

## Phạm vi bằng chứng và việc AI local cần làm

1. Review lần lượt shared relationship fix `da3f0abb8d93b9f705594251113f4aafeace7fd1`, nullable fix `ac340c48bcd73b0775e1dad27a53ea9853653728`, và commit Batch 04 trên nhánh Người 1. Người 2 cần dùng chung hai baseline fixes khi tích hợp để tránh áp hai lần hoặc đo sai mốc.
2. Focused selector và actual Maven commands ở `commands.json`; H2 full minimum mới nằm trong `acceptance-plan.json`. Dùng biến bí mật/môi trường test sẵn có của local, tạo build/report/JaCoCo mới và không gộp execution data cũ.
3. Chạy PostgreSQL main/finance/bank/clan trên disposable PG16 đúng guard, rồi acceptance đủ năm nhóm trên cùng source/production bytecode với gate 90% khi đủ coverage. Giữ nguyên 43 native classes và minima 323/69/22/18.
4. Tiếp tục các nhánh thiếu theo CSV. Mục tiêu 739 là tích lũy trong toàn phạm vi Người 1; một Batch 04 chưa đại diện cho hoàn thành mục tiêu.

**Chưa chạy/xác minh:** mọi nhóm PostgreSQL, native lock/race/migration, storage vật lý và expiry URL thật, combined coverage acceptance; nguyên nhân nội bộ của hai lượt full bị đứng và SQL performance trên dữ liệu tích lũy nhiều cây. Storage/signing được mock; repository-boundary tests kiểm quyết định service, không chứng minh SQL paging/performance. Interleaving purge và missing-asset sau flush là lỗi được chèn xác định, không phải cuộc đua native. Guest read rate-limit budget có thể tăng theo thiết kế và được tách khỏi snapshot bảo toàn nội dung/quyền. Kết quả 69 finance PASS do AI local cung cấp thuộc input trước đây, không phải kết quả commit này.

## Hai lượt full chưa hoàn tất và isolation chỉ trong lớp mới

Hai lượt dưới đây dùng cùng source trước isolation và đều dừng tiến độ tại `FamilyGraphSharingDecisionIntegrationTest`. Số ca/XML chỉ tính các report đã hoàn tất; **không lượt nào là full PASS**.

| Run | Ca / XML đã hoàn tất | Exit | Trạng thái |
| --- | ---: | ---: | --- |
| `p1-batch04-full-h2-01` | 3.697 / 213 | 130 | `INTERRUPTED_NOT_PASS` |
| `p1-batch04-full-h2-02` | 3.697 / 213 | 143 | `TERMINATED_FOR_STALL_NOT_PASS` |

Lượt full 01 được ngắt để điều tra. Lượt full 02 được monitor kết thúc sau 180.909 giây không có tiến độ, với ngưỡng 180 giây. Lần lấy thread dump qua JVM attach thất bại với `AttachNotSupportedException`; không có stack Java dùng được để xác định statement, lock hoặc GC đang gây đứng. **Nguyên nhân nội bộ chưa được xác minh.**

Chẩn đoán `p1-batch04-volume-diagnostic-01` chạy `BranchGraphContinuationIntegrationTest` (11 ca) rồi lớp graph mới (25 ca) trên datasource H2 dùng chung nguyên trạng: **36/36 PASS, 2 XML**. Đây là Maven goal `test`, tái sử dụng build từ `p1-batch04-focused-03`; không phải fresh full gate và không dùng coverage của lượt này. Việc hai lớp chạy cùng vẫn PASS chưa chứng minh lượng dữ liệu đơn thuần là nguyên nhân hai lần đứng.

Điều chỉnh sau đó chỉ đặt H2 datasource URL riêng và thêm Javadoc trong **lớp mới** `FamilyGraphSharingDecisionIntegrationTest`. Mọi test body giữ nguyên byte-for-byte, gồm toàn bộ business assertions và fixture bổ sung **10.000 hồ sơ / nguồn 10.002 hồ sơ**. DDL mode, halt-on-error, PostgreSQL compatibility mode, transactions, production và **mọi fixture/test cũ dùng chung giữ nguyên bytes**. Proof before/after SHA, equality và quyết định nằm trong `batch04-isolation-verified.json` / `batch04-family-isolation-decision.json`; `family-cases.json`, `source-comparison.json` và `results.json` cùng ghi `classLocalFixtureChanges`.

Lượt full PASS cuối trong bảng kết quả là lượt mới hoàn tất bình thường trên source sau isolation, với focused kiểm lại cả lớp cũ 11 ca. Metadata bộ theo dõi lượt full cuối được giữ ở `runtime-monitor.json`; terminatedForStall = false. Metadata monitor của full 02, chẩn đoán từng lượt và decision/proof đều được sao chép vào hồ sơ cùng SHA256SUMS. Không cộng số ca hoặc JaCoCo từ hai lượt bị ngắt hay diagnostic vào kết quả cuối. Isolation phục vụ kiểm quyết định nghiệp vụ; không chứng minh nguyên nhân đã được sửa hoặc SQL performance trên dữ liệu tích lũy nhiều cây/ở PostgreSQL.

## Hồ sơ kiểm chứng

Independent validation đối chiếu testcase thực với suite counters, identity retention, method mapping, source manifests, **1.410 production class hashes**, JaCoCo package/class/source/line counters, exit code và BUILD SUCCESS. Baseline nullable có **1.736 file src/POM**, toàn bộ được giữ nguyên; final chỉ thêm 8 file test. `baseline-validated.json`, `progress-baseline-validated.json`, `full-validated.json`, `focused-validated.json`, `source-comparison.json`, `coverage-comparison.json` và SHA256SUMS là hồ sơ sạch; không sao chép log/properties chứa credentials. Ngưỡng 90% và mẫu số LINE/BRANCH không bị hạ để lấy PASS.
