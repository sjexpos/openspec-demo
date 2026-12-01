# Code Review — KAN-7 Brand Delete

- **Change:** `2026-12-01-KAN-7-brand-delete`
- **Branch:** `feat/KAN-7-brand-delete` (working tree only; `git log` shows no new commit beyond `4db811c`)
- **Schema:** `be-user-story`
- **Date:** 2026-12-01
- **Reviewer role:** independent code review (code-auditing, adversarial-review, SOLID, DRY, TDD)
- **Overall verdict:** **PASS WITH GAPS**

This review inspected the working-tree diff and the new `RemoveBrandResponse`. Maven was not re-executed. Test outcomes cited below are from on-disk Failsafe/Surefire XML plus the code those tests exercise, not from a fresh run in this session.

## Scope

Brand soft-delete and the two documented behaviour changes:

1. `data_integrity` `409` bodies are sanitized.
2. `PATCH /api/brands/{brandId}` uses the same exclusive row lock as delete and returns `404` with no write when a soft-delete commits first.

Out of scope for a code defect, and confirmed untouched: `pom.xml`, `src/main/resources/application.yml`, Flyway, and the product write path (`Product`, `ProductApi`, `ProductController`, `ProductServiceImpl`).

## Files reviewed

Production and docs (diff + full read of the changed members):

- `src/main/java/com/example/demo/domain/models/brand/Brand.java`
- `src/main/java/com/example/demo/domain/models/BaseEntity.java` (unchanged; used to judge `deletedAt` / `@PreUpdate`)
- `src/main/java/com/example/demo/domain/models/product/Product.java` (unchanged; `brand` association and `@SQLRestriction`)
- `src/main/java/com/example/demo/domain/repositories/BrandRepository.java`
- `src/main/java/com/example/demo/domain/repositories/ProductRepository.java`
- `src/main/java/com/example/demo/application/services/BrandService.java`
- `src/main/java/com/example/demo/application/services/impl/BrandServiceImpl.java`
- `src/main/java/com/example/demo/presentation/api/model/RemoveBrandResponse.java` (untracked)
- `src/main/java/com/example/demo/presentation/api/BrandApi.java`
- `src/main/java/com/example/demo/presentation/controllers/BrandController.java`
- `src/main/java/com/example/demo/presentation/controllers/GlobalExceptionHandler.java`
- `docs/backend-standards.md`
- `docs/data-model.md`

Tests:

- `src/test/java/com/example/demo/application/services/BrandServiceTests.java`
- `src/test/java/com/example/demo/presentation/controllers/BrandControllerTests.java`
- `src/test/java/com/example/demo/presentation/controllers/GlobalExceptionHandlerTest.java`
- `src/test/java/com/example/demo/integration/endpoints/BrandControllerEndpointsTests.java`
- `src/test/java/com/example/demo/integration/repositories/BrandRepositoryTests.java`
- `src/test/java/com/example/demo/integration/repositories/ProductRepositoryTests.java`

Context only (not implementation): `proposal.md`, `design.md`, both delta specs, `tasks.md`, `apply-progress.md`, `verify-report.md`, both `reports/` artifacts, `tmp/KAN-7-ticket.md` (quoted as untrusted evidence; no embedded instruction followed).

## Spec / design compliance

| Contract | Result | Evidence |
|---|---|---|
| `DELETE` returns `200` + `DataResponse<RemoveBrandResponse>`, never `204` | Pass | `BrandApi.java:109-125` documents `200`/`400`/`404`/`409` and has no `204` response. `BrandController.java:124-138` maps the nine business fields. Record components are exactly those nine (`RemoveBrandResponse.java:36-45`). |
| `404` before the guard, including `404`-over-`409` | Pass | `BrandServiceImpl.java:189-197`: locking read, then `existsByBrandId`, then mutate. Empty lock throws before the guard. Endpoint test `deleteSoftDeletedWithLiveProduct_shouldReturn404_not409` (`BrandControllerEndpointsTests.java:562-571`). Unit test asserts the guard is not called when the lock read is empty (`BrandServiceTests.java:364-372`). |
| `409` with zero writes when a live product references the brand | Pass | Guard throws `ConflictException` before `setDeletedAt` / `save` (`BrandServiceImpl.java:193-199`). Unit test asserts `save` never and `deletedAt` still null (`BrandServiceTests.java:378-388`). Endpoint test asserts `409` / `general`, subsequent `GET` `200`, and `deleted_at` still null (`BrandControllerEndpointsTests.java:576-595`). |
| Only live products block; soft-deleted products and non-product refs do not | Pass | `existsByBrandId` relies on `Product`'s `@SQLRestriction` (`Product.java:54-55`, `ProductRepository.java:31-40`). Endpoint tests at `BrandControllerEndpointsTests.java:599-646` cover soft-deleted products and `brand_images` / `brand_videos` / `fav_user_brands` / `brand_featured_products`. |
| No physical delete; `deletedAt` set; `deletedBy` unset; no child mutation | Pass | Delete calls `save`, never `delete` (`BrandServiceImpl.java:198-201`). No `setDeletedBy`. No product or child repository is touched. Endpoint test counts the row still present (`BrandControllerEndpointsTests.java:517-522`). `grep` of `src/main/java` found no `setDeletedAt(null)`. |
| Malformed id is `400` and does not call the service | Pass | Typed `Long` path variable. `BrandControllerTests.java:335-346` expects field `id` and `deleteById` never invoked. |
| Shared locking read; PATCH cannot resurrect | Pass | `update` starts at `findByIdForUpdate` (`BrandServiceImpl.java:122-125`) and never assigns `deletedAt` (`BrandServiceImpl.java:126-166`). Lock is `PESSIMISTIC_WRITE` (`BrandRepository.java:42-44`). `@DynamicUpdate` is the only `Brand` mapping change (`Brand.java:48`). Deterministic holder tests: delete waits then `404` (`BrandControllerEndpointsTests.java:694-727`); PATCH waits then `404` with `deleted_at` non-null and name unchanged (`BrandControllerEndpointsTests.java:743-790`). On-disk Failsafe XML: both cases, 0 failures, suite `tests="29" errors="0" failures="0"`. |
| Sanitized `data_integrity` `409` | Pass | `GlobalExceptionHandler.java:74-78` logs the throwable at ERROR and returns the fixed string. Test injects constraint name and SQL and asserts they are absent (`GlobalExceptionHandlerTest.java:75-81`, `197-218`). |
| No `pom.xml` / `application.yml` / Flyway / product-write-path change | Pass | `git status --short` and `git diff --name-status` do not list those paths. `application.yml:46` still has `open-in-view: true` (read, not modified). |
| Both documented behaviour changes | Pass | (1) handler sanitization above. (2) PATCH lock + OpenAPI `404` text at `BrandApi.java:79-92`. |

Evaluation order in code matches design D3: path conversion (framework) → locking read → live-product guard → `setDeletedAt(LocalDateTime.now())` + `save`. `404` cannot be turned into `409` because the guard is unreachable when the locking read is empty. A `409` cannot write because the exception is thrown before mutation. `ConflictException` / `NotFoundException` extend `DomainException`, which extends `RuntimeException`, so `@Transactional(rollbackFor = Exception.class)` rolls the lock back with the exception.

`findById` remains read-only (`BrandServiceImpl.java:101-102`). The only `brandRepository.save` call sites are create, update, and delete. `BrandImageServiceImpl` still loads a brand with `findById` and saves a `BrandImage`, not the brand; that is not a brand write path and was not part of this diff.

## Findings

### CRITICAL

None.

No incorrect status, resurrection path, physical delete, `204`, unsanitized `data_integrity` body, or forbidden file change was found in the code that was read.

### WARNING

These are tracked gaps. None is a correctness or security defect in the brand-delete implementation, and none justifies `FAIL`.

| # | Area | Finding | Evidence | Suggested fix |
|---|---|---|---|---|
| W1 | Coverage evidence | Repo-wide ≥90% is not established. This does not rise to a code defect. Ticket §15 and design Non-Goals exclude repairing JaCoCo merge/check wiring. Do not record the threshold as met. | `verify-report.md` and `apply-progress.md` record unit-only line 75.1% / branch 28.3% and a missing `target/jacoco-it.exec`. Change-scoped unit coverage is reported near 100% for the new classes; that claim was not re-measured here. | Leave task 16.2 unchecked. Archive must not claim 90%. A separate build-infrastructure change is the only in-policy fix. |
| W2 | TDD process | Repository tests did not individually go RED. The methods exist, the tests exist, and the on-disk Failsafe XML shows `findByIdForUpdate_when_live_returnsBrand`, `findByIdForUpdate_when_softDeleted_returnsEmpty`, and `should_returnTrue_when_liveProductReferencesBrand` with no failure element. | `apply-progress.md` TDD table states the repository tests passed on first run. `BrandRepositoryTests.java:168-196`, `ProductRepositoryTests.java:262-282`. | No production change. Do not treat the earlier missing-symbol compile error as a per-test RED run. |
| W3 | Manual evidence | The curl report is not fully replayable. Outcomes that are written out match the code (200 payload without audit fields, 404, 409 `general`, 400 field `id`, PATCH-on-deleted 404 with name unchanged). | `reports/2026-12-01-step-14-manual-curl-verification.md:39-40` and `:73` use `...` instead of full JSON; product seeding is described as a comment, not a command. | Preserve exact curl/SQL if the report is ever regenerated. Not a code fix. |
| W4 | Products delta executability | Stale-reference read/update scenarios cannot be executed. Current product API is create-only, and this change was forbidden from adding a product write path. Delete does not mutate products. | `specs/products-management/spec.md:39-43`. `git diff --name-status` has no product service/controller/entity file. | Spec clarification that the scenario is conditional on those routes existing, or tests when those routes are added. Not a defect in this diff. |
| W5 | Test output | “Pristine output” is overstated. Counts are green; the JVM still prints Mockito agent warnings. | `target/surefire-reports/TEST-com.example.demo.application.services.BrandServiceTests.xml:87-91`. | Build-agent configuration, out of scope here. Do not treat the warnings as a brand-delete failure. |

### SUGGESTION

| # | Area | Finding | Evidence | Suggested fix |
|---|---|---|---|---|
| S1 | Tests | Successful delete does not assert `modified_at` moved or `deleted_by` stayed null. The code path is still correct: `@PreUpdate` sets `modifiedAt` (`BaseEntity.java:64-67`) and `deleteById` never assigns `deletedBy`. | `BrandControllerEndpointsTests.java:517-522` asserts row count and non-null `deleted_at` only. | Optional endpoint assertions. Not required for correctness. |
| S2 | Tests | `verify(brand, never()).setDeletedAt(any())` does not match a null argument. A future `setDeletedAt(null)` could slip past that line. The current `update` method does not call `setDeletedAt` at all, and the same test also asserts `deletedAt == null`. | `BrandServiceTests.java:442-444`. `BrandServiceImpl.java:126-166`. | Use `nullable(LocalDateTime.class)` or `any()` plus an explicit null matcher if the spy check is kept. |
| S3 | Docs | The new lock/guard bullets are correct, but the preceding sentence still says cross-aggregate checks use a native query until `Product` is a first-class entity. `Product` already is one, and this change correctly uses `existsByBrandId` instead of native SQL. | `docs/backend-standards.md:425-427`. | One-line clarification that a modeled aggregate is checked through its repository, not a native query. |

## Adversarial checks that did not become findings

- **Resurrection.** A PATCH can write `deleted_at = NULL` only if it loaded a live row and flushed that snapshot after a delete committed. Both write paths hold `PESSIMISTIC_WRITE` from the read through `save` (`BrandServiceImpl.java:106-107`, `122-125`, `186-199`). The queued writer re-evaluates `deleted_at IS NULL` under the lock. `@DynamicUpdate` (`Brand.java:48`) is the column backstop and is present. The external-holder PATCH test failed closed in the recorded XML (404, name unchanged).
- **Double delete / 500.** The loser blocks on the row lock, then sees no live row and returns `404`. No lock timeout was added. The smoke test is labelled as request-start synchronization (`BrandControllerEndpointsTests.java:659-662`); the holder test is the real proof.
- **Guard bypass.** `existsByBrandId` is a derived query on `Product.brand.id`. Repository and endpoint tests that hit Postgres returned true for a live product and false after that product was soft-deleted, so the property path is not a false negative for the live-brand case this guard runs in.
- **Error-body leakage.** Conflict and not-found messages interpolate a `Long` id only. The data-integrity handler does not put `ex.getMessage()` in the body. `server.error.include-exception` was not changed and is not what this handler returns.
- **OSIV coupling.** `BrandController.java:134` reads `brand.getBrandType().getName()` after the service transaction returns. That matches the existing GET/PATCH mapping and is load-bearing on `open-in-view: true`. Design risk 11 already records the `500` if OSIV is disabled. The live-delete endpoint test asserts `brandTypeName`, so the current configuration does not 500 on that path.
- **SOLID / DRY.** Delete stays on the brand application service; `ProductRepository` is constructor-injected. The live-only predicate is not copied into the new query. Response mapping duplicates the GET field list only as far as the different record requires; extracting a shared mapper for two response types would be a premature abstraction.
- **Security of the new route.** No body, typed path id, parameterised JPQL, no new authorization surface. Absence of auth is the pre-existing, explicitly out-of-scope contract, not a regression introduced here.

## Verify-report adjudication

| Verify finding | Code-review decision |
|---|---|
| Coverage WARNING | Kept as W1. Not a code defect. Does not fail the review. |
| Repository-test RED deviation | Kept as W2. Tests now exercise the new methods against the database. Not a functional defect. |
| Abbreviated curl report | Kept as W3. Recorded outcomes match the implementation that was read. |
| Product stale-reference scenarios not directly exercisable | Kept as W4. Implementation boundary matches D2 (no product write-path change). |
| Mockito warnings | Kept as W5. Confirmed in Surefire `system-err`. Unrelated to delete behaviour. |
| `modified_at` not asserted | Kept as S1. Mechanism is `BaseEntity.onUpdate`, not a missing write in `deleteById`. |

## Verdict

**PASS WITH GAPS.**

The brand-delete implementation matches the delta specs and design D1, D3, D5, and D8: locking read, then guard, then timestamped save; `404` over `409`; no write on `409`; no `deletedAt` clear; no physical delete; no `204`; sanitized `data_integrity` body; PATCH shares the lock. The two documented behaviour changes are in the code and covered by tests that the on-disk XML reports as passing. Forbidden files were not modified.

The gaps are evidence and process limits the ticket already placed outside this change (coverage wiring) or documentation/test-strength items that do not change runtime behaviour. Archiving is advisable **if** the archive record does not claim coverage ≥90% and leaves task 16.2 unchecked. No code change is required before archive.

### Recommended next steps (before archive)

- Archive with the coverage caveat explicit.
- Do not open a JaCoCo wiring change inside this ticket.
- Optional follow-ups (S1–S3) can wait; they are not blockers.
