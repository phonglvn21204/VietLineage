# BE coverage Người 1 — Batch 05A Tree Navigation

Baseline chung: `2a05713d0cf080ca3b57547fef5ab872c2e162f9`.

Local đã xác minh baseline trước Batch 05A:
- focused quan hệ: 60/60 PASS;
- full H2: 5.636/5.636 PASS;
- PostgreSQL quan hệ: 30/30 PASS;
- JaCoCo H2: LINE 92,74%; BRANCH 13.497/16.488 = 81,86%.

## Phạm vi

Chỉ thêm:
`src/test/java/com/company/project/module/familytree/controller/TreeNavigationLinkDecisionIntegrationTest.java`

Không sửa production, fixture dùng chung, POM, migration, assertion cũ, ngưỡng hoặc exclusion.

10 phương thức test / 20 invocation nghiệp vụ mới:
- pending invitation bị ẩn nếu source archived, merged, erasure-pending, identifiers-removed hoặc clan mất owner;
- code malformed và code đúng định dạng nhưng không tồn tại đều không addressable;
- invitation expired/revoked không thể preview hoặc accept;
- không thể accept vào chính source clan;
- target tree ngoài clan hoặc focus ngoài tree không được partial approve;
- không thể tạo active link thứ hai cho cùng source member + target tree;
- active link stale phải bị ẩn khi source/target archived hoặc target clan/tree reference bị thiếu;
- clan không liên quan không thể revoke;
- revoke pending idempotent và không ghi audit lần hai;
- source owner có thể revoke active cross-clan link.

Các request bị từ chối so sánh row `tree_navigation_links` và số audit trước/sau.

## Verification trong phiên web

**NOT RUN.** Phiên web hiện không có checkout/Maven runner và nhánh không có GitHub Actions run/status. Không dùng số baseline cũ để gán PASS cho test mới.

Local review nên chạy focused trước:
`TreeNavigationLinkIntegrationTest,TreeNavigationLinkDecisionIntegrationTest`

Sau đó chạy fresh full:
`mvn clean install`

Nếu cả hai PASS, đo lại LINE/BRANCH và delta riêng của `TreeNavigationLinkServiceImpl`, rồi cập nhật handoff trước khi lấy SHA này làm mốc tiếp theo.
