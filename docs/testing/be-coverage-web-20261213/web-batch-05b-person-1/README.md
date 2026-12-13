# BE coverage Người 1 — Batch 05B lớn

Baseline: `e852ef3548eebc03968adea677a9785800432eb6`, đã được local xác minh: **5.656/5.656 H2 PASS**, 306 XML, 0 failure/error/skip; LINE **26.247/28.296 = 92,76%**, BRANCH **13.518/16.488 = 81,99%**.

Batch này gom 8 lớp test mới, khoảng **170 invocation nghiệp vụ/boundary**. Không sửa production, fixture dùng chung, POM/migration, assertion cũ, JaCoCo threshold hoặc exclusion.

## Mapping

- Familytree / import: GenealogyImportPlanning document failure/roundtrip; GenealogyImportInput allowlist/version/ID/depth/size; GenealogyImportInventory canonical fingerprint + ID dedupe.
- Familytree / duplicate: MemberDuplicateMatcher malformed/exact-date boundaries, contradiction warnings, score floor, gender/name short-circuit.
- Familytree / kinship: KinshipCustomTerms proof-aware fallback and configured vocabulary across ancestor/descendant/peer/in-law/partner.
- Website: LocalSharingScope constructor/version/duplicate-review invariants; LocalProtectedSharingPolicy reviewed identity, draft/published revisions, access-code/exchange/grant lifetime truth tables.
- Storage: WebsiteMediaObjects private configuration, canonical object keys, cross-scope seal prevention, HEAD metadata/ETag/signature/copy recheck, dependency failure masking.

Các integration suites Location/ProfileShare/ChangeProposal/MemberAccountLink hiện có đã được đối chiếu và đã phủ sâu các happy/reject/atomicity paths, nên batch này không tạo bản sao chỉ để tăng coverage.

## Expected test count

Nếu tất cả lớp mới chạy đúng như static mapping: baseline 5.656 + khoảng 170 = khoảng **5.826** testcase/invocation trong full H2. Đây chỉ là expected mapping, **không phải kết quả PASS**.

## Verification

Phiên web: **NOT RUN**. Không có checkout/Maven runner; nhánh không có GitHub Actions status để dùng thay thế.

Local review:
1. Có thể chạy focused 8 lớp mới để chẩn đoán compile/assertion nhanh.
2. Chạy một lần fresh `mvn clean install` trên SHA cuối.
3. Xác nhận giữ đủ 5.656 ca baseline và lấy số ca mới thực tế.
4. Lấy JaCoCo LINE/BRANCH trước/sau và delta riêng theo target/module.
5. Nếu full PASS thì mới dùng SHA cuối làm mốc tiếp theo.

Không force-push, merge hoặc deploy.
