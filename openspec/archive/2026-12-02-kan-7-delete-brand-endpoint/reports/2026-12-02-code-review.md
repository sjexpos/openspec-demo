# Code Review — kan-7-delete-brand-endpoint

**Change**: `kan-7-delete-brand-endpoint` (branch `feat/KAN-7`, uncommitted working tree; no commits for this change)
**Date**: 2026-12-02
**Reviewer mode**: code-review sub-agent (read-only; no production code, specs, design, tasks, or prior reports modified)
**Schema**: `be-user-story`
**Sources**: `openspec/changes/kan-7-delete-brand-endpoint/` (`proposal.md`, `design.md`, `specs/brands-management/spec.md`, `specs/products-management/spec.md`, `tasks.md`, `apply-progress.md`, `verify-report.md`, Step N+1 and manual-curl reports); `tmp/KAN-7-enriched-us.md`; `git diff` of the 8 tracked files plus the 3 new untracked Java files; standards `AGENTS.md`, `docs/backend-standards.md`, `docs/data-model.md`, `src/main/resources/application.yml`.
**Skills applied**: adversarial-review, code-auditing, solid-principles, dry-principle.

## Verdict

**PASS WITH GAPS**

0 CRITICAL, 0 MAJOR, 4 MINOR, 1 SUGGESTION. No blocking defect. The change may proceed to archive.

## Scope

Files reviewed (working-tree diff on `feat/KAN-7`):

| Path | Role |
|---|---|
| `docs/data-model.md` | Retirement restriction, sole marker, no-index note |
| `src/main/java/com/example/demo/application/services/BrandService.java` | `deleteById` + D-11 `@implNote` |
| `src/main/java/com/example/demo/application/services/impl/BrandServiceImpl.java` | resolve → guard → soft delete |
| `src/main/java/com/example/demo/domain/repositories/ProductRepository.java` | derived `existsByBrandId` |
| `src/main/java/com/example/demo/presentation/api/BrandApi.java` | `DELETE /{id}` status surface |
| `src/main/java/com/example/demo/presentation/controllers/BrandController.java` | pure mapper |
| `src/main/java/com/example/demo/presentation/api/model/RemoveBrandResponse.java` | new, exactly 7 fields |
| `src/test/java/com/example/demo/application/services/BrandServiceTests.java` | U1–U5 |
| `src/test/java/com/example/demo/presentation/controllers/BrandControllerTests.java` | C1–C6 |
| `src/test/java/com/example/demo/integration/endpoints/BrandDeleteEndpointsTests.java` | E1–E10 |
| `src/test/java/com/example/demo/integration/repositories/BrandDeleteGuardRepositoryTests.java` | R1–R4 |

Also inspected, unchanged, to check prohibited-file and wiring constraints: `Brand.java`, `BaseEntity.java`, `Product.java`, `BrandRepository.java`, `GlobalExceptionHandler.java`, `ConflictException.java`, `DispensaryServiceImpl.java`, `ServiceTest.java`, `application.yml`, `RemoveDispensaryResponse.java`.

`git status --short` shows only the expected tracked modifications plus untracked `openspec/changes/`, `RemoveBrandResponse.java`, `BrandDeleteEndpointsTests.java`, and `BrandDeleteGuardRepositoryTests.java`. No migration, no `@Version`, no `@EntityGraph` / `JOIN FETCH`, no lock, isolation override, or retry was added.

## Adversarial review

**Scope**: KAN-7 `DELETE /api/brands/{id}` working-tree changes on `feat/KAN-7`
**Sources**: delta specs, proposal, design D-1..D-11, tasks, verify-report (PASS WITH WARNINGS, 0 CRITICAL), enriched user story, uncommitted diff

### Spec and task alignment

- Ordering is implemented as binding → resolution → guard → retirement. `BrandApi` binds `{id}` as `Long`; `BrandServiceImpl.deleteById` loads the brand and throws `NotFoundException` before `existsByBrandId`; only a live brand reaches the guard; soft delete is `setDeletedAt` + `save`.
- Status surface is exactly `{200, 400, 404, 409}`: `@ResponseStatus(OK)`, type-mismatch `400` left to the existing handler, `NotFoundException` → `404` field `general`, `ConflictException` → `409` field `general`. No `204`. No new handler.
- `RemoveBrandResponse` is a record with exactly `id`, `name`, `description`, `email`, `stateLicense`, `brandTypeName`, `adminId`. The controller maps only those fields. Forbidden audit, lifecycle, and social fields cannot leak through this type.
- Guard is derived `existsByBrandId`. Step N+1 SQL capture shows `select p1_0.id from products ... brand_id=? fetch first ? rows only` with `deleted_at IS NULL`, not a count and not a native `EXISTS`. R1–R4 cover live, absent, soft-deleted product, and soft-deleted brand.
- D-11 `@implNote` is on `BrandService.deleteById`. No `@Version`, affected-row check, lock, or retry. Overlap is documented, not arbitrated. Sequential retry is E3.
- Single `@Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)` on `deleteById`. Controller has no `try/catch` and no `orElseThrow`.
- `docs/data-model.md` records the live-product `409`, `deleted_at` as the only retirement marker, `@PreUpdate` audit of `modified_at`, and that no index exists on `products.brand_id`.
- Prohibited files were not modified. `ServiceTest` already exposes a `ProductRepository` `@MockitoBean`, so the new constructor dependency wires without a test-base change.

### Checks that held (not findings)

- **404 before 409**: U2/U5 assert `ProductRepository` has no interactions when resolution fails. E8 retires the brand first, leaves a live product, and expects `404`.
- **409 leaves the brand readable and the product unchanged**: E5 GET still returns the brand; E9 reads `products.deleted_at` and expects null. Manual curl recorded the required message (`Brand 2 cannot be deleted because it is used by products`) and field `general`.
- **No physical delete on the request path**: U1 verifies `save` once and `delete` / `deleteById` never. Endpoint teardown `DELETE FROM brands` is test cleanup only, and products are deleted first, matching `ProductEndpointsTests` and design risk 4.
- **Soft-deleted products do not block**: R3 and E6. `@SQLRestriction("deleted_at IS NULL")` on `Product` is what the derived query relies on; captured SQL includes that predicate.
- **Statement budget**: prior SQL capture is 3 transactional + 1 `brand_types` select after commit. `application.yml` has `open-in-view: true`. This matches D-9 / NFR-10. It is an accepted, documented coupling, not a defect in this change.
- **Accepted concurrency exceptions are not implemented as locks**: no isolation override, no retry, no repair path. D-8 and D-11 remain documented contracts. No test forces the overlap, as required.
- **Security of the new surface**: path id is bound to `Long` (no string concatenation into SQL); the guard is a derived query; logs use a placeholder for the id; the `409` message states the spec-required fact and does not include product rows or secrets. Absence of authentication matches every other brands operation and is an explicit non-goal, not a new privilege boundary.
- **SOLID / DRY**: controller stays a mapper; service depends on repository interfaces (DIP). The cross-aggregate read on `ProductRepository` is the closed D-5 choice, not an extra domain service. Response-field mapping is similar to `toGetBrandResponse` but is a different contract; extracting it would couple unrelated shapes. Test fixture duplication is acceptable under the DRY rule that tests stay self-contained.

### Verify-warning disposition

None of the four verify warnings rises to a review blocker.

| Verify warning | Review judgment |
|---|---|
| W-1 E1–E10 written after the endpoint was green | Process deviation, already disclosed. The class exists and `mvn verify` recorded 10/10. It does not hide a missing scenario. Not a behavior defect. |
| W-2 `Brand*,Product*` selector fails under Surefire | Command/plugin-split issue. Full unit (221) and Failsafe (104) runs were green. Not an implementation defect. |
| W-3 SpotBugs skipped | Not re-run in this review. The production diff is small and has no exposed mutable reps, no string-built SQL, and no resource leak on the request path. Not elevated without a reproduced finding. |
| W-4 coverage not measured | Evidence gap, not a demonstrated miss. New branches are exercised by U1–U5, C1–C6, E1–E10, and R1–R4. Do not treat an unmeasured 90% threshold as a failure. |

### Findings

| Severity | Area | Finding | Evidence | Suggested fix (code / spec / tests) |
|----------|------|---------|----------|--------------------------------------|
| Minor | Tests / list exclusion | E1's display name says the retired brand is removed from list reads, but the list call only asserts HTTP 200. A regression that still returned the retired id in `GET /api/brands` would pass. Get-by-id 404 and E2's `deleted_at` write make a real list leak unlikely (`findAll` uses the same `@SQLRestriction`), so this is a proof gap, not an observed bug. | `BrandDeleteEndpointsTests.java:230-231` | Tests: assert the retired id is absent from `$.data`. Non-blocking. |
| Minor | Tests / U3 | U3 is named as the already-deleted case but stubs `findById` to `Optional.empty()`, the same path as U2. The in-memory `deletedAt == null` filter (`BrandServiceImpl.java:168`) is never executed. It also does not assert the guard is not queried. Integration E3/E8 cover the real `@SQLRestriction` path, so production behavior is not contradicted. | `BrandServiceTests.java:375-385`; filter at `BrandServiceImpl.java:166-173` | Tests: return a brand with `deletedAt` set and assert `NotFoundException` plus no guard/save. Non-blocking; the filter is defense-in-depth. |
| Minor | Tests / response contract | C1 proves forbidden fields are absent and pins `id`, `name`, and `brandTypeName`, but `description`, `email`, `stateLicense`, and `adminId` are only `.exists()`. A swapped constructor argument among those fields would still pass. Source mapping is correct on inspection. | `BrandControllerTests.java:294-298`; mapping at `BrandController.java:128-135`; record at `RemoveBrandResponse.java:20-27` | Tests: pin the four values from `liveBrand`. Non-blocking. |
| Minor | Tests / unrelated edit | The existing PATCH invalid-email test lost `jsonPath("$.status").value(400)` with no stated reason. HTTP 400 is still asserted via `status().isBadRequest()`, and sibling tests in the same class still assert `$.status`. This weakens an unrelated assertion; it does not change production behavior. | `BrandControllerTests.java:273-274` (removed expectation visible in the working-tree diff) | Tests: restore the body status assertion. Non-blocking. |
| Suggestion | Tests / 409 message | Automated tests do not pin the full "used by products" phrase. U4 only checks that the message contains the id. The phrase is present in code and was recorded by the manual curl report. | `BrandServiceImpl.java:178-179`; `BrandServiceTests.java:397`; curl report §4 | Tests (optional): assert the phrase in U4 or E5. |

No CRITICAL or MAJOR findings.

## Spec / design conformance

| Decision / requirement | Result |
|---|---|
| D-1 / status surface `{200,400,404,409}`; brand-in-use is `409`, not `400` | Conforms. Only unbound `Long` is `400`. |
| D-2 / D-3 `200` + seven-field `RemoveBrandResponse`; path `{id}` `Long` | Conforms. |
| D-4 / D-5 live products only; derived first-match `existsByBrandId`; no count, no native `EXISTS` | Conforms. SQL capture and R1–R4 agree. |
| D-6 / D-7 `setDeletedAt` + `save`; throwing `Brand` return; never `repository.delete` | Conforms. |
| D-8 check/retire window accepted; no lock, isolation override, retry, or repair | Conforms. Not a defect. |
| D-9 four statements; mapping after commit; no `@EntityGraph` | Conforms with recorded SQL evidence. OSIV dependency is documented and currently true. |
| D-10 no migration, no `products.brand_id` index | Conforms. Documented in `docs/data-model.md`. |
| D-11 `@implNote`; overlap may both return `200`; sequential retry is `404` | Conforms. E3 covers the sequential contract only. |
| Products-management creation-time resolvability | No change to `ProductServiceImpl`. Existing product endpoint tests were reported green by verify. This review did not re-run them. |
| Prohibited files / constructs | Conforms. |

## Recommendation

Archive is advisable. The production path matches the specs and D-1..D-11. The four minors are test-tightness and one unexplained assertion removal; none is incorrect runtime behavior, a security hole, or a spec violation. Verify W-1..W-4 stay visible as process/evidence caveats and do not block archive.

Do not treat D-8, D-11, the missing `products.brand_id` index, or the OSIV lazy `brandType` read as defects to fix before archive. They are closed, documented contracts.

### Recommended next steps (before archive)

- Optional, non-blocking: tighten E1 list absence, U3 filter coverage, C1 field values, and restore the PATCH `$.status` assertion.
- Proceed to archive via `opsx-archive`. Do not reopen design to add `@Version`, a lock, a count query, or an index in this change.

## Status

Final verdict `PASS WITH GAPS`.
