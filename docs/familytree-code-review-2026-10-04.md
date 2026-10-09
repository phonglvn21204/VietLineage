# Review thiết kế và code module familytree

Ngày 04/10/2026. Scope: production/test của familytree, Java maintenance liên quan và quy ước style. Các thay đổi có sẵn ở module khác không thuộc lần review này.

Module phù hợp kiến trúc modular monolith của dự án sau các sửa dưới đây. Trước review, cấu trúc domain đã đúng nhưng import, vị trí helper và ranh giới response chưa nhất quán. Đây không phải chứng nhận mọi nghiệp vụ/văn hóa đã được nghiệm thu production.

## Findings đã sửa

| Mức | Trước review | Sửa và bằng chứng |
|---|---|---|
| P2 | Fully qualified annotation/type trong thân code, gồm @org.springframework.core.annotation.Order(0); nhiều wildcard imports | Import tường minh, @Order(0)/@Slf4j; main/test không còn qualified type trong code hoặc wildcard. Chuẩn hóa indent 4 spaces, statement và block điều khiển |
| P2 | service chứa 11 concrete helper/read model bên cạnh các use-case interface | 10 collaborator vào support, FamilyGraphSnapshot vào model; cập nhật caller/test/maintenance. service chỉ còn 13 interface; impl có 13 implementation |
| P2 | Graph/kinship response dùng nested type của class trong service | DTO riêng + FamilyGraphMapper; giữ tên trường/ngày và cờ JSON parent/partnership từ getter; có test contract |
| P2 | Scoped handler đặt trong controller; lỗi gia phả dùng trực tiếp BusinessException chung | GenealogyException/GenealogyExceptionHandler vào familytree/exception; giữ HTTP status/errorCode. Business log chỉ mã lỗi, không message có thể chứa PII; có test |

## Cấu trúc hiện tại

```text
module/familytree/
  controller/       HTTP binding, validation, service interface, privacy headers
  dto/request/      Input contract, allowlist, omission/null
  dto/response/     HTTP representation
  service/          Use-case interfaces
  service/impl/     Orchestration, transaction và implementation
  repository/       Persistence; Criteria extension cho search có ranking/ACL
  entity/           JPA aggregates và GenealogyDate value
  enums/            Kiểu/trạng thái nghiệp vụ
  mapper/           MapStruct, gồm authorized graph → HTTP DTO
  exception/        Lỗi nghiệp vụ và advice theo module
  model/            Immutable graph snapshot nội bộ
  support/          Validator, calculator, authorization, audit, normalizer
```

Controller không inject repository, EntityManager hoặc service implementation. Transaction đọc/ghi đặt ở implementation; privacy process vẫn giữ transaction hold → storage I/O ngoài transaction → transaction scrub. Đường sửa cấu trúc tiếp tục lấy database tree lock trước kiểm tra và ghi; version/unique/cycle/cardinality được giữ.

support là collaborator thực tế của module, không phải use-case API. Calculator dùng dữ kiện đã được authorize, không tự query thêm hồ sơ kín. Normalizer không phụ thuộc repository/service implementation nên entity callback, repository search và maintenance cùng tái sử dụng được. DTO tái sử dụng GenealogyDate như structured value; không xuất JPA aggregate/account/collection ra response.

## Exception cho mỗi module

- Lỗi thuộc riêng nghiệp vụ nằm tại module/<domain>/exception, kế thừa BusinessException khi cần giữ contract errorCode/HTTP status. familytree đã dùng GenealogyException.
- Common giữ lỗi dùng chung: BadRequestException, ResourceNotFoundException, AccessDeniedException, ServiceUnavailableException và các lỗi chung khác. Không sao chép những class này vào từng module.
- Scoped advice chỉ áp vào controller của module. GlobalExceptionHandler tiếp tục xử lý lỗi chung.
- Module khác chưa có custom exception class riêng để di chuyển. Chỉ tạo exception package khi có lỗi/handler đặc thù; không tạo folder rỗng hoặc subclass giống nhau chỉ để đủ cây thư mục.

Quy ước đã ghi trong .agent/rules/code-style-guide.md. Không thêm formatter dependency/plugin vào pom.xml; formatter chỉ chạy cục bộ cho đợt review.

## Xác minh thực chạy

| Kiểm tra | Kết quả |
|---|---|
| Sau chuẩn hóa style, full H2 clean install | 607/607 PASS, 0 fail/error/skip |
| Sau refactor package/DTO/exception, full H2 clean install | 609/609 PASS, 0 fail/error/skip |
| Sau refactor, full PostgreSQL 16.15 clean install | 609/609 PASS, 0 fail/error/skip; DB mới, Flyway V1 + Hibernate validate |
| PostgreSQL schema bypass-service | 4/4 PASS: partial unique/cardinality, cùng cây, self/canonical/legacy, consent slot |
| Java maintenance sau đổi package | dry-run compile/run thành công; 289 fixture profiles, 0 thiếu search values; không mutate |
| javac parser, 148 main Java files | 0 qualified type trong code, 0 wildcard, 0 control flow thiếu block, 0 concrete class ở service, 0 controller/response boundary violation, 0 package/path mismatch |
| Diff whitespace trong phạm vi module/script/style | PASS |

Hai test mới kiểm JSON graph DTO (ngày, trường được phép, parent/partnership) và module business handler (status/code, log không có message PII). HTTP/concurrency/privacy/search/kinship regressions vẫn nằm trong full suite. PostgreSQL dùng container test riêng cổng 15436; Twilio/mail/storage upstream mock, không gửi thông báo hoặc gọi bucket thật.

Đã gặp hai import cũ của SourceEvidenceServiceImpl ở lần compile sau chuyển package; sửa về support rồi chạy lại full build thành công. Không giảm assertions hay dùng Hibernate update để che lỗi.

Schema và thuật toán không được thiết kế lại trong review này. Benchmark/upgrade trước review vẫn là bằng chứng của lần đo/thử trước; không công bố lại như đã đo sau refactor. Điều kiện nghiệm thu vocabulary, converter lịch âm, private bucket/retention và frontend vẫn ghi ở genealogy-search-test-report.md. Không commit/push/deploy.
