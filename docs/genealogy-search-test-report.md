# Báo cáo backend gia phả và tìm kiếm

Ngày 05/10/2026. Nền main `65f8d77`, nhánh làm việc `codex/genealogy-search`. Phạm vi người dùng xác nhận: backend/API cho tìm hồ sơ và tra quan hệ hai người; frontend hoãn. Không có quản lý chi hoặc chức danh trưởng chi/trưởng họ.

Mới nhất ngày 05/10: GET kinship hỗ trợ chọn `kinshipVocabulary`/`kinshipJuniorAddress` theo request trên cùng cây, không mutate settings/graphVersion và giữ cấu trúc/đường/quyền. Focused **42/42** (17 query + 25 settings), full H2 clean install **758/758**, 73 suite, 0 fail/error/skip. Parser 192 file PASS. Docker Desktop không khởi động do socket `dockerInference` không truy cập được; PostgreSQL, build image backend và script smoke mới chưa chạy. Kết quả PG741/smoke30 dưới đây thuộc ngày 04/10.

Mới nhất ngày 04/10: [stack local PostgreSQL/MinIO và fakedata](local-development.md), full H2/PG17 Docker **741/741** mỗi môi trường và smoke API/S3 thật **30/30**. Thêm hai test config cho path-style/external presigner endpoint; database demo 3 cây/84 hồ sơ tách database regression. [Refactor resolver xưng hô](kinship-resolver-refactor-2026-10-04.md) trước đó đạt 739/739, [bộ xưng hô vùng miền/gia đình](kinship-vocabulary-implementation-2026-10-04.md) đạt 737/737. Review package/mapper trước bộ từ đạt H2/PG16 609/609; xem [báo cáo review](familytree-code-review-2026-10-04.md). Các lượt SQL constraints/upgrade/baseline, benchmark và kết quả PG16 bên dưới thuộc phiên trước, không được chạy lại cho stack local.

## Kết quả thực chạy

| Kiểm tra | Kết quả | Phạm vi |
|---|---|---|
| Full H2, clean install sau parameter xưng hô | 758/758 PASS, 0 fail/error/skip | 73 suite; 17 HTTP test mới, halt-on-DDL-error; giữ cấu hình và dữ kiện quan hệ qua các request |
| Focused query/settings | 42/42 PASS | Ba vùng trên cùng cây, hai parameter/fallback độc lập, affinity/hai chiều, policy/override, invalid/blank, ACL và nonmutation |
| Parser familytree sau parameter | 192 file PASS | 156 production + 36 test; 0 inline qualified type/wildcard/unbraced/boundary/package violations |
| PostgreSQL / live Docker / smoke cập nhật ngày 05/10 | NOT RUN | Docker Desktop lỗi khởi động ở socket dockerInference; Python smoke syntax PASS, thêm 3 check query cùng cây chưa thực chạy |
| Full H2, clean install sau cấu hình S3 local | 741/741 PASS, 0 fail/error/skip | 72 suite toàn repository; thêm 2 StorageConfigTest |
| Full PostgreSQL 17.10 Docker, clean install sau cấu hình S3 local | 741/741 PASS, 0 fail/error/skip | DB mới vietlineage_local_regression_20261004, cổng 15432; Flyway V1 + Hibernate validate, không chạy suite lên DB demo |
| Docker backend/DB/MinIO và seed | PASS | Image backend compile/runtime Java 17; backend/DB/MinIO healthy, init/seed exit 0; 3 cây/84 hồ sơ, seed rerun không nhân bản và wrong DB guard exit 3 |
| Smoke API và MinIO thật | 30/30 PASS | Login/search/alias/scope/kinship; public PUT/GET, private PUT/HEAD/conditional Copy/signed GET, anonymous/outsider bị chặn; scripts/smoke-local-dev.py |
| Full H2, clean install sau refactor resolver | 739/739 PASS, 0 fail/error/skip | 71 suite toàn repository; H2 bật halt-on-DDL-error |
| Full PostgreSQL 17.10, clean install sau refactor resolver | 739/739 PASS, 0 fail/error/skip | 71 suite; DB genealogy_kinship_refactor_20261004 mới, cổng 15434; Flyway V1 + Hibernate validate, schema 50 bảng ứng dụng |
| Focused resolver/order/vocabulary/settings sau tách code | 138/138 PASS, 0 fail/error/skip | 8 resolver + 2 order helper + 103 vocabulary + 25 settings/API |
| VietnameseKinshipVocabularyTest | 103/103 PASS trong cả hai full run | Ma trận preset/hai chiều, missing/conflicting/truncated proof, override, CON, nuôi/pháp lý/lịch sử, affinity và giới tính phối ngẫu |
| KinshipVocabularySettingsIntegrationTest | 25/25 PASS trong cả hai full run | Default/persist/omission/clear, đầu vào sai không ghi một phần, chặn coercion JSON, 403/409 và HTTP kinship dùng settings đã lưu |
| VietnameseKinshipResolverTest và KinshipOrderResolverTest | 10/10 PASS trong cả hai full run | 8 resolver cũ + 2 test mới bảo vệ phạm vi nhóm cha/mẹ và nguồn thiếu cạnh trong snapshot |
| Parser familytree production + tests sau refactor resolver | 191 file PASS | 156 production + 35 test; 0 inline qualified type/wildcard/unbraced control flow/lỗi package hoặc boundary |
| Full H2, clean install sau bộ xưng hô, trước refactor resolver | 737/737 PASS, 0 fail/error/skip | Baseline lịch sử; H2 bật halt-on-DDL-error |
| Full PostgreSQL 17.10 sau bộ xưng hô, trước refactor resolver | 737/737 PASS, 0 fail/error/skip | Baseline lịch sử; DB genealogy_kinship_vocabulary_20261004, Flyway V1 + Hibernate validate |
| Fresh PostgreSQL 17.10, schema sau bộ xưng hô | 6/6 PASS, 0 fail/error/skip | Phiên trước refactor; SQL bypass service, defaults/enum, 16 term code, PK/FK, nhãn rỗng/control/HTML/40 ký tự |
| Upgrade bản sao main sang schema 50 bảng PG17 | 34/34 PASS, 0 fail/error/skip | Phiên trước refactor; 25 settings/kinship HTTP + 6 schema + 3 legacy; Flyway tắt riêng trước baseline, Hibernate validate; backfill 3 rows rồi 0 |
| Sau baseline schema 50 bảng PG17 | 9/9 PASS, 0 fail/error/skip | Phiên trước refactor; 6 schema + 3 legacy; Flyway bật và Hibernate validate, history BASELINE version 1; không repair history đã apply |
| Full H2, clean install sau review trước bộ xưng hô | 609/609 PASS, 0 fail/error/skip | Thêm graph DTO contract và scoped business handler |
| Full PostgreSQL 17.10 trước review/bộ xưng hô | 607/607 PASS, 0 fail/error/skip | Kết quả lịch sử; DB test rỗng, Flyway V1 + Hibernate validate |
| Fresh schema PostgreSQL 17.10 | 189/189 PASS ở lần kiểm tra schema đầu | 185 familytree + 4 kiểm tra SQL bypass service; snapshot query đã tối ưu |
| Upgrade từ schema main trên PG17 | 33/33 PASS | Schema checks, API flow, merge, consent, privacy; sau sửa sequence/default cho 6 bảng mới |
| Legacy sau backfill/Flyway baseline | 17/17 PASS | 3 legacy + 10 tree security + 4 SQL schema; không dùng update để che thiếu schema |
| Benchmark PG17 | 1/1 PASS | 10k/50k hồ sơ, 3 warmup + 20 samples/case, HTTP MockMvc + JWT |
| Full PostgreSQL 16.15, clean install sau review | 609/609 PASS, 0 fail/error/skip | Container test mới cổng 15436, Flyway V1 + Hibernate validate; không dùng DB của dự án khác |
| Fresh schema PostgreSQL 16.15 | 4/4 PASS | SQL bypass service: cardinality/partial unique, cùng cây, canonical/self/legacy, consent NULL/slot consistency |
| Upgrade từ bản restore main trên PG16 | 48/48 PASS, 0 fail/error/skip | 4 schema + 3 legacy + 3 API flow + 13 lifecycle/merge + 7 consent + 8 privacy + 10 tree security; Flyway tắt riêng trước baseline, Hibernate validate |
| Flyway baseline rồi đọc dữ liệu legacy PG16 | 17/17 PASS, 0 fail/error/skip | 3 legacy + 10 tree security + 4 SQL schema; Flyway bật và Hibernate validate |

Lệnh full: `mvn -q clean install -Duser.timezone=UTC -Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true`. PostgreSQL thêm `-Dspring.profiles.active=postgres` và DB_URL/DB_USER/DB_PASS, JWT_SECRET/OTP_PEPPER qua env. Twilio credentials rỗng; mail/Goong/S3 upstream được mock ở các test liên quan, không gửi thông báo thật. Không ghi secrets vào repository hoặc report.

Hai test DataJpa của Location dùng `AutoConfigureTestDatabase.Replace.NONE` để profile postgres thực sự chạy PostgreSQL; mặc định H2 vẫn dùng datasource H2 của ứng dụng. Full PG chạy trên DB mới vì fixture OTP có số điện thoại cố định và DB giữ dữ liệu giữa các lần chạy. Unique verified_phone vẫn được giữ; không đổi production rule hoặc giảm assertions để bỏ qua va chạm fixture.

## Đo hiệu năng và quyết định

Máy Windows, Core i7-14700F 20 cores/28 threads, RAM 31.8 GiB, Java 22.0.2 (source target Java 17), PostgreSQL 17.10 native, JVM benchmark Xmx2g. Tải một client tuần tự, fixture parent DAG cân bằng. Đây không phải benchmark throughput/concurrency production.

| Dataset | Search p95 lớn nhất | Kinship p95 lớn nhất | SQL/request | Phạm vi kết quả |
|---|---:|---:|---|---|
| 10.000 | 27,9 ms | 351,1 ms | search 6; kinship 9 | Đủ trong source/depth budgets của fixture |
| 50.000 | 73,1 ms | 345,7 ms | search 6; kinship 9 | Kinship SEARCH_LIMIT_REACHED do source cap 10k; search thuộc tính vẫn toàn tập |

Trước tối ưu: kinship p95 2.683,4 ms/10k và 9.234,8 ms/50k. Nguyên nhân query snapshot truyền tập 10k ID vào mỗi endpoint/order predicate. Giờ truy vấn dùng prefix ID đã sắp xếp, kèm ACL/tree/archive và endpoints được authorize riêng: giữ đúng tập đã nạp, tránh hàng chục nghìn bind parameters. Không thêm cache/graph DB/fuzzy dependency. Index partial merged_into_id phục vụ FK checks khi delete/merge; đã quan sát cleanup 50k bị quét lại toàn bảng nếu thiếu index này.

Chi tiết SQL EXPLAIN và heap delta: [benchmark sau tối ưu](genealogy-search-benchmark-2026-10-04.md), [trước tối ưu](genealogy-search-benchmark-before-2026-10-04.md). EXPLAIN là predicate đại diện, không phải toàn bộ ranking Criteria. Heap delta là peak observed used heap trừ đầu case, không phải retained-memory sau GC. Không đổi source cap thành 50k để che kết quả bị giới hạn. Pair filter 1000 candidates, ancestor state/pair/path limits vẫn được báo rõ.

## Ma trận T01–T48

Tên class dưới đây nằm trong `src/test/java/com/company/project/module/familytree`. PASS chỉ là phạm vi kỹ thuật đã assert; các bước cần người xác nhận ghi riêng.

| Nhóm | Bằng chứng và giới hạn |
|---|---|
| T01 | BloodKinshipCalculatorTest.identityNeedsNoAncestryAndIsDirectional; KinshipIntegrationTest.crossTreeOutsiderNoJwtAndInvalidQueryDenied |
| T02 | BloodKinshipCalculatorTest.directParentUsesRoleIndependentlyOfGender/grandparentShowsMaternalSide; GenealogyApiFlowIntegrationTest đảo hai chiều |
| T03 | fullSiblingsDeduplicateCommonFatherAndMother; VietnameseKinshipResolverTest thứ bậc theo parent |
| T04 | knownDifferentMothersAllowHalfSiblingConclusion; role độc lập gender |
| T05 | missingOtherParentDoesNotBecomeHalfOrFullSibling |
| T06 | VietnameseKinshipResolverTest.maternalYoungerSisterIsDi/descriptivePolicyUsesMeaningInsteadOfRegionalTitle; cần gia đình nghiệm thu tên gọi địa phương |
| T07 | uncleCanBeYoungerThanNephewWithoutChangingGeneration; youngerUncleRemainsUncleEvenWhenNephewOlder; quan hệ hôn phối giữ mô tả cấu trúc |
| T08 | cousinsUseParentOrderEvenWhenTheirAgesOpposite/cousinAgeOrderOnlyWhenSelected |
| T09 | identicalDatesAndUnknownGenderDoNotInventOrder |
| T10 | cousinRemovedKeepsDifferentAncestorDistances; generation không lấy từ generationLevel nhập tay |
| T11 | adoptionShortcutNeverReplacesBloodCousinRelationship; FamilyKinshipCalculatorTest.adoptionDoesNotCreateBloodParentAndIsQualifiedInFamily |
| T12 | guardianIsNotAutomaticallyAdoptiveOrBiologicalParent; parentSpouseDoesNotBecomeBiologicalParent; FOSTER_CARE giữ cơ sở riêng |
| T13 | singleParentWithoutMarriageIsAccepted; adoptionAndBiologicalParentCanCoexist; không suy parent từ spouse |
| T14 | RelationshipTemporalEvaluatorTest 9 ca; spouseEpisodesAreCanonicalAndHistoryCanRepeat; separationIsNotDivorceOrDeath |
| T15 | daughterInLawAndParentOfSpouseUseCorrectDirection; affinity paths giữ family basis, không blood |
| T16 | bloodRelationAndSpousalShortcutAreSeparateLayers |
| T17 | cousinsShareOneStructuralRelationThroughTwoGrandparents |
| T18 | independentMaternalAndPaternalCousinRelationsArePreserved; pedigreeCollapsePreservesMoreThanOnePathWithoutCallingItCycle |
| T19 | sameSurnameWithoutSourcesIsUndetermined; private intermediate không bị coi là bằng chứng “không họ hàng” |
| T20 | descriptivePolicyUsesMeaningInsteadOfRegionalTitle; không rõ thứ bậc/giới tính trả mô tả và missingFacts; regional vocabulary cần xác nhận |
| T21 | directAssertionDoesNotInventParentsOrCommonAncestor/assertionConflictingWithParentGraphIsAmbiguous |
| T22 | parent role độc lập gender, BIO age bất thường chỉ warning, kind/legal/source riêng. Không đánh giá tư cách pháp lý/ART từ thuật toán; ca pháp lý/nguồn thực tế cần review chuyên môn |
| T23 | cyclesAndSelfAreBlockedButSpouseCyclesAreAllowed; updateRevalidatesCycleVersionAndUnknownFieldsAtomically |
| T24 | concurrentOppositeParentsCommitAtMostOneEdge; unique/cardinality/composite FK bypass service trong GenealogyPostgresSchemaVerification |
| T25 | concurrentMergeOfTheSamePreviewHasOneWinner; doubleApprovalHasOneWinner; consent confirm race, PATCH stale version; quyền đổi có hiệu lực với request mới |
| T26 | GenealogyDateTest 8 ca; partialBirthNeverCreatesLegacyJanuaryFirst; DTO giữ độ chính xác |
| T27 | lunarDatePreservesUnknownLeapAndNoConversion; approximateAndLunarStartHaveNoInventedSolarBounds |
| T28 | lunarDeathAnniversaryHasNoInventedDeathYearOrConvertedSchedule; policyChosenWithoutGuessingLunarConversion. Scheduling NOT_SCHEDULED: chưa converter VN được kiểm chứng |
| T29 | rawText/UNSPECIFIED/UNKNOWN round-trip, không tính Can Chi hoặc tuổi mụ; nguồn lịch thực tế cần đối chiếu, không bịa năm từ tên năm |
| T30 | invalidCombinedEditRollsBackWholeProfile; conservative bounds của ngày BEFORE/AFTER/RANGE/APPROXIMATE |
| T31 | knownImpossibleParentBirthIsBlockedButDeathBeforeChildIsAllowed; deceasedCanHaveNoDateAndMissingIsDistinct |
| T32 | VietnameseNameNormalizerTest; diacriticsDAndUnicodeFormsMatchWithoutChangingDisplay |
| T33 | unicodeSingleCharacterAndUnknownLifeAreAccepted; courtesyAndPenNamesHavePrivateSourceNotes; multipleAliasesCountOneMemberAndNeverCombineDifferentAliases |
| T34 | globalRankPrecedesPagination; cross-tree/name collision không auto merge; commit merge đòi owner và versions |
| T35 | missingJwtAndOutsiderDeniedAndOneCharacterStillSearchable; token/whitespace/rank/paging contract |
| T36 | literalWildcardAndQuotesCannotTurnIntoSqlPatterns; unknownFiltersAndInvalidRangesHaveExplicitClientErrors. Fuzzy chưa bật, không hứa sửa lỗi gõ |
| T37 | repeatedAncestorDistancesRemainVisibleInsteadOfUsingManualGeneration; scalarFiltersRespectRecordedPartialYearsAndHometown |
| T38 | FamilyTreeSecurityIntegrationTest + clan/auth regression: persisted owner/ACTIVE membership, owner-null, banned, role giả, API cũ/mới |
| T39 | privateMembersAliasesAndOtherTreesNeverAffectCounts; hiddenIntermediateAndPrivateReferenceDoNotOpenScope; privateEvidenceHiddenFromListCountAndDetail |
| T40 | MemberAccountLinkSecurityIntegrationTest; ordinaryReaderAndLegacyUserLinkCannotClaimAnotherIdentity. Proxy/minor representation không có flow tự claim; xác minh danh tính thực tế qua vận hành |
| T41 | mergePreservesAliasesEvidenceEventsMediaAndMostRestrictedVisibility; hard delete referenced trả 409 |
| T42 | selfEdgeAndCycleDetectedBeforeCommit; mergeCannotCreateCompetingBiologicalParents; longerCycleAndOrderConflictPreventMerge |
| T43 | truncatedTraversalDoesNotClaimExactTotal; depthCutoffNeverClaimsNoRelationship; benchmark 50k limited được assert |
| T44 | GenealogyApiFlowIntegrationTest sau approve/đổi visibility; aliases replacement/version; không cache dữ liệu gia phả |
| T45 | FamilyGraphIntegrationTest repeated ancestor/identity/limits, ID ổn định trong snapshot. Highlight/canvas/mobile/keyboard thuộc frontend đã hoãn |
| T46 | PG16/17 fresh schema/upgrade/full regression đã PASS như phần kết quả. H2 không được dùng để khẳng định lock/index PostgreSQL |
| T47 | SourceEvidenceSecurityIntegrationTest + PrivateEvidenceFileStorageTest; exception/GenealogyExceptionHandlerTest kiểm log DB/business không có PII. Bucket anonymous GET/CDN thực tế **chưa kiểm**; không set confirmation flag trước kiểm thật |
| T48 | MemberPrivacyIntegrationTest: self link, banned requester, hold/version/retry, URL expiry, metadata/alias/index/notes purge, không restore. Cross-tree/key sai/merged require manual; graph/audit giữ lại không được gọi là anonymous |

## Schema, chuyển dữ liệu và rollback

V1 hiện có 50 bảng ứng dụng/join, thêm Flyway history khi migrate. Phiên bộ xưng hô mới nhất migrate fresh PG17.10 rồi Hibernate validate; bản V1 trước đó có 49 bảng đã verify trên PG16/17. DB main 65f8d77 tạo bằng code main trong checkout riêng. Fixture legacy trước upgrade: 3 profiles, 4 statements (gồm cross-tree và self), 1 evidence, 1 JSON proposal. Phiên này restore bản sao fixture main vào genealogy_kinship_upgrade_20261004 (PG17), chạy script transaction từ 43 lên 50 bảng, đối chiếu 3/4/1/1 rows giữ nguyên và defaults NORTHERN/CHAU; Java backfill 3 rows rồi 0, schema/settings/legacy 34/34 PASS. Sau upgrade mọi statement cũ disputed/restricted, 1 cross-tree tree_id NULL. Legacy userId không sinh consent; URL file cũ không trả/cấp signed GET; JSON cũ không thực thi.

Backfill Java lần đầu đổi 3 rows, lần hai 0 trên cả hai phiên bản PostgreSQL; dùng cùng Unicode normalizer với API. Backup custom-format đã restore vào DB riêng và kiểm lại counts/schema cũ trước khi thử script cuối; không reset DB người dùng. Khi restore vào PG16, dùng pg_restore 17 xuất SQL và bỏ riêng SET transaction_timeout (chỉ có ở PG17); 43 bảng main trở thành 49 bảng sau upgrade, giữ 3/4/1/1 rows fixture. Lỗi thiếu sequence/default được phát hiện bởi test ghi dữ liệu, đã sửa và chạy lại từ bản restore sạch. Existing Flyway history bị từ chối, không repair checksum hoặc tự baseline DB chưa verify. Chỉ sau 48/48 và Hibernate validate trên PG16 mới đăng ký BASELINE version 1; chạy lại 17/17 với Flyway bật.

Hướng dẫn/operator commands: [genealogy-schema/README.md](genealogy-schema/README.md), [inventory.sql](genealogy-schema/inventory.sql), [upgrade SQL](genealogy-schema/upgrade-from-main-65f8d77.sql), [Java maintenance](../scripts/GenealogySchemaMaintenance.java). Script được kiểm trên nguồn schema main được ghi rõ; DB triển khai thực tế vẫn phải inventory/restore rehearsal theo dữ liệu của đơn vị.

## Điều kiện trước dữ liệu production

- Nghiệm thu bảng xưng hô với đại diện gia đình; DESCRIPTIVE là fallback và policy là lựa chọn riêng.
- Converter lịch âm VN và scheduling chưa triển khai: giữ nguồn, precision, leap/day30 policy, không tự tính ngày giả.
- Private bucket/versioning/object-lock/lifecycle và anonymous access phải kiểm thật. Mock HEAD/copy/sign/purge không chứng minh policy cloud hay antivirus. Provider không hỗ trợ kiểm versioning sẽ giữ privacy processing lỗi/retry, không báo đã xóa.
- Privacy COMPLETED chỉ direct identifiers trong scope tự động, còn restricted graph/IDs/consent/audit. Public/shared media, text ở hồ sơ khác và backup cần xử lý theo retention trước attestation; không khôi phục backup cũ để tái xuất dữ liệu đã xử lý privacy mà chưa reconcile ledger.
- Flyway 9.22 đi cùng Boot 3.2.5 có warning version PostgreSQL mới hơn mức chính thức được thư viện test; report là kết quả thực chạy, không khẳng định support policy của nhà cung cấp.
- Frontend/E2E UI, owner recovery/delegation và production throughput/multi-instance load test thuộc đợt tiếp theo. Không commit/push/deploy trong phiên này.
