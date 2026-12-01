# Tasks — KAN-7 Brand Delete

> Change: `2026-12-01-KAN-7-brand-delete` · Schema: `be-user-story` (Mandatory Steps Enforcement applied).
> Source of truth: `proposal.md`, `design.md`, `specs/brands-management/spec.md`,
> `specs/products-management/spec.md`, and the condensed `[enhanced]` KAN-7 ticket
> (`tmp/KAN-7-ticket.md`, §§9–14). All technical artifacts in English only.
>
> Report-path convention (from the schema): reports are written under
> `specs/<change-name>/reports/` relative to this change folder
> (`openspec/changes/2026-12-01-KAN-7-brand-delete/`). Here `<change-name>` resolves to
> `2026-12-01-KAN-7-brand-delete` and `YYYY-MM-DD` to the execution date; create the
> `reports/` directory under the change folder if it is absent.
>
> TDD: every behaviour starts with a failing test (RED), then minimal code (GREEN), then
> refactor; record red/green evidence. In Java a test referencing a not-yet-existing member
> fails at test-compilation — add the minimal signature/stub in GREEN so it compiles and then
> fails on its assertion before implementing the behaviour.
>
> The orchestrator forbids git commits during the automatic chain: create the feature branch
> (Step 0) but do NOT commit. No task in this file performs a `git commit`.

## 0. Setup: Create Feature Branch (MANDATORY) - FIRST STEP

- [x] 0.1 Create and switch to the feature branch `feat/KAN-7-brand-delete` from the current base branch (`git switch -c feat/KAN-7-brand-delete`); verify with `git branch --show-current` that it prints `feat/KAN-7-brand-delete` and follows the `feat/[ticket-id]` convention.
- [x] 0.2 Confirm no code changes exist yet on the new branch before any implementation; verify by running `git status --porcelain` and confirming tracked source files are unchanged.

## 1. Setup: Development Environment (MANDATORY) - SECOND STEP

- [x] 1.1 Run `make init` to set up the development environment (Postgres dev/test databases, Flyway migrations, LocalStack S3/SQS resources, `env.properties`); verify the command exits 0 and `env.properties` is generated with `db.dbname`, `testing.db.dbname`, `s3.bucket.assets` and `sqs.events.assets` entries.
- [x] 1.2 Confirm the required services are reachable (Postgres on `localhost:5432`, LocalStack on `localhost:4566`) and both dev/test databases have applied Flyway migrations; verify by checking `make init` output and running `mvn flyway:info` against both databases.

## 2. TDD RED: Service Unit Tests — BrandServiceTests

- [x] 2.1 In `src/test/java/com/example/demo/application/services/BrandServiceTests.java`, write the failing test for the `deleteById` happy path: soft-delete via the locking read exactly once, `save` once, and `findById` never called; verify the test is RED (fails because `deleteById` is not implemented), not a typo or unrelated error.
- [x] 2.2 Write the failing test that `deleteById` returns `404` (`NotFoundException`) when `findByIdForUpdate` is empty (missing or already soft-deleted brand); verify the test is RED for the expected reason.
- [x] 2.3 Write the failing test that `deleteById` returns `409` (`ConflictException`) when `existsByBrandId` is true and writes nothing (`save` never called); verify the test is RED for the expected reason.
- [x] 2.4 Write the failing test that `update` resolves the brand via `findByIdForUpdate` and never calls `findById`; verify the test is RED for the expected reason.
- [x] 2.5 Write the failing test that `update` throws `404` when the locking read cannot resolve the brand; verify the test is RED for the expected reason.
- [x] 2.6 Write the failing test that `update` never assigns `deletedAt` (no `setDeletedAt(null)`, no clearing of `deleted_at`); verify the test is RED for the expected reason.
- [x] 2.7 Run the targeted service tests and confirm all six new tests are RED (fail because the delete/locking behaviour is missing), recording the failure reasons; verify by reading the Surefire/compiler output.

## 3. TDD RED: Controller Unit Tests — BrandControllerTests

- [x] 3.1 In `src/test/java/com/example/demo/presentation/controllers/BrandControllerTests.java`, write the failing test for `DELETE` returning `200` with the new `RemoveBrandResponse` payload containing no audit fields; verify the test is RED for the expected reason.
- [x] 3.2 Write the failing test for `DELETE` returning `404` (service throws `NotFoundException`); verify the test is RED for the expected reason.
- [x] 3.3 Write the failing test for `DELETE` returning `409` (service throws `ConflictException`); verify the test is RED for the expected reason.
- [x] 3.4 Write the failing test for a non-numeric `brandId` returning `400` with the service never invoked; verify the test is RED for the expected reason.
- [x] 3.5 Run the targeted controller tests and confirm all four new tests are RED, recording the failure reasons; verify by reading the Surefire/compiler output.

## 4. TDD RED: Endpoint Integration Tests — BrandControllerEndpointsTests

- [x] 4.1 In `src/test/java/com/example/demo/integration/endpoints/BrandControllerEndpointsTests.java`, write the failing test for a live unreferenced brand: `DELETE` → `200`, then `GET` → `404` and the brand absent from the list, and the row not physically removed; verify the test is RED for the expected reason.
- [x] 4.2 Write the failing `404` tests: non-existent id, delete twice (second `404`), pre-soft-deleted brand, and `404`-over-`409` (already soft-deleted while a live product still references it); verify the tests are RED for the expected reason.
- [x] 4.3 Write the failing guard tests: live-product guard → `409` with the brand still retrievable and nothing written; only soft-deleted products reference → `200`; non-product references (`brand_images`, `brand_videos`, `brand_featured_products`, `fav_user_brands`) → `200` with those rows still present; verify the tests are RED for the expected reason.
- [x] 4.4 Write the failing test for a non-numeric `brandId` → `400`; verify the test is RED for the expected reason.
- [x] 4.5 Write the failing concurrent-delete smoke test (CyclicBarrier two-thread: exactly one `200`, one `404`, never `409`/`500`), honestly labelled a concurrent-request smoke test that synchronises request starts, not lock acquisition; verify the test is RED for the expected reason.
- [x] 4.6 Write the failing deterministic delete lock test: an external transaction holds `SELECT ... FOR UPDATE` on the brand row, the endpoint request is observed not completing while the lock is held, the holder commits the soft-delete, and the endpoint then finishes `404` (the pre-fix implementation returns `200` and issues a second write); verify the test is RED for the expected reason.
- [x] 4.7 Write the failing deterministic PATCH-vs-DELETE test: the same external `FOR UPDATE` holder blocks a `PATCH`, which must finish `404` with `deleted_at` still non-null and the name unchanged; verify the test is RED for the expected reason.
- [x] 4.8 Write the failing tests that `PATCH` after a committed delete → `404` with no write, and `PATCH` on a live brand still → `200`; verify the tests are RED for the expected reason.
- [x] 4.9 Add teardown that deletes children before the parent in the order `products` → `brand_images` → `brands` → `brand types` (a soft-deleted child still holds the FK); verify teardown runs cleanly with no FK violation.
- [x] 4.10 Run the targeted endpoint tests and confirm all new tests are RED, recording the failure reasons; verify by reading the Failsafe/compiler output.

## 5. TDD RED: Repository Tests — ProductRepositoryTests & BrandRepositoryTests

- [x] 5.1 In `src/test/java/com/example/demo/integration/repositories/ProductRepositoryTests.java`, write the failing tests that `existsByBrandId` is `true` for a live product and `false` when only soft-deleted products exist; verify the tests are RED for the expected reason.
- [x] 5.2 In `src/test/java/com/example/demo/integration/repositories/BrandRepositoryTests.java`, write the failing test that `findByIdForUpdate` returns the live brand and excludes the soft-deleted one; verify the test is RED for the expected reason.
- [x] 5.3 Run the targeted repository tests and confirm all new tests are RED, recording the failure reasons; verify by reading the Failsafe/compiler output.

## 6. TDD RED: Handler Test — GlobalExceptionHandlerTest

- [x] 6.1 In `src/test/java/com/example/demo/presentation/controllers/GlobalExceptionHandlerTest.java`, write the failing test that a `DataIntegrityViolationException` maps to `409` with field `data_integrity` and the fixed message `"The operation conflicts with existing data"`, and that the body contains no constraint names or SQL text; verify the test is RED for the expected reason.
- [x] 6.2 Run the targeted handler test and confirm it is RED, recording the failure reason; verify by reading the Surefire/compiler output.

## 7. TDD GREEN: Domain Entity — Brand.java

- [x] 7.1 Add `@DynamicUpdate` to `src/main/java/com/example/demo/domain/models/brand/Brand.java` as the only entity change (leave `@SQLDelete`, `@SQLRestriction` and `BaseEntity` unchanged); verify by inspecting the annotation and confirming no other mapping changed via `git diff` on `Brand.java`.
- [x] 7.2 Confirm no `@Version`, no `@SQLDelete` change and no schema change were introduced; verify via `git diff` on `Brand.java` showing only the `@DynamicUpdate` addition.

## 8. TDD GREEN: Repositories — BrandRepository & ProductRepository

- [x] 8.1 Add `Optional<Brand> findByIdForUpdate(Long id)` to `src/main/java/com/example/demo/domain/repositories/BrandRepository.java` with `@Lock(PESSIMISTIC_WRITE)` and `@Query("SELECT b FROM Brand b WHERE b.id = :id")`, plus JavaDoc (used by both write paths; a write overlapping a committed soft-delete observes no row); keep `findById` for reads and do NOT add `findByIdAndDeletedAtIsNull`; verify the method/annotations are present and `BrandRepositoryTests` (5.2) passes.
- [x] 8.2 Add `boolean existsByBrandId(Long brandId)` to `src/main/java/com/example/demo/domain/repositories/ProductRepository.java` (live-only via `Product`'s `@SQLRestriction`, mirroring `existsByOcpc`), with JavaDoc; verify the method is present and `ProductRepositoryTests` (5.1) passes.

## 9. TDD GREEN: Application Service — BrandService & BrandServiceImpl

- [x] 9.1 Add `Brand deleteById(Long id) throws NotFoundException, ConflictException;` to `src/main/java/com/example/demo/application/services/BrandService.java` with JavaDoc; verify the interface compiles and the signature matches the contract.
- [x] 9.2 In `src/main/java/com/example/demo/application/services/impl/BrandServiceImpl.java`, inject `ProductRepository` via constructor injection (DIP, no `new` of the repository); verify the constructor parameter is present and the class compiles.
- [x] 9.3 Change `update`'s first statement from `findById` to `findByIdForUpdate`, never assign `deletedAt` in `update`, and leave the partial merge and `save` unchanged; verify `BrandServiceTests` (2.4, 2.5, 2.6) pass and `findById` is no longer used in `update`.
- [x] 9.4 Implement `deleteById` in the documented order — locking read (`findByIdForUpdate`) → empty → `NotFoundException` (`404`); guard `existsByBrandId` → true → `ConflictException` (`409`, nothing written); `setDeletedAt(LocalDateTime.now())` + `save`; `@Transactional(rollbackFor = Exception.class, propagation = REQUIRED)`; `log.info` on success and `log.warn` on guard rejection — with JavaDoc describing the guard order, shared locking read, `409` rationale and the never-clear-`deletedAt` invariant; verify `BrandServiceTests` (2.1, 2.2, 2.3) pass and the evaluation order is locking-read → guard → mutation.
- [x] 9.5 Confirm `deleteById` never physically removes the row, leaves `deletedBy` unset, and does not touch products or child rows; verify by code inspection and the endpoint test (4.1).

## 10. TDD GREEN: Presentation — RemoveBrandResponse, BrandApi, BrandController, GlobalExceptionHandler

- [x] 10.1 Create `src/main/java/com/example/demo/presentation/api/model/RemoveBrandResponse.java` as a record with exactly `id, name, description, email, stateLicense, brandTypeName, logoImageUrl, adminId, enabled` (no audit fields), with JavaDoc; verify the record exists with exactly those components.
- [x] 10.2 In `src/main/java/com/example/demo/presentation/api/BrandApi.java`, add `@DeleteMapping("/{id}")` with `@PathVariable Long id`, no request body, and `@ApiResponses` documenting `200`/`400`/`404`/`409` (never `204`); extend the PATCH `@Operation`/`404` description with the concurrent-delete case; verify the OpenAPI annotations are present and no `204` is documented.
- [x] 10.3 In `src/main/java/com/example/demo/presentation/controllers/BrandController.java`, map the `deleteById` result to `DataResponse<RemoveBrandResponse>` (like `RemoveDispensaryResponse`), deriving `brandTypeName` from `Brand.brandType`; verify `BrandControllerTests` (3.1–3.4) pass and the response carries no audit fields.
- [x] 10.4 In `src/main/java/com/example/demo/presentation/controllers/GlobalExceptionHandler.java`, sanitize `handleDataIntegrityViolation`: fixed message `"The operation conflicts with existing data"`, field `data_integrity`, status `409` unchanged, raw exception logged at ERROR (never `ex.getMessage()` in the body); verify `GlobalExceptionHandlerTest` (6.1) passes and the body contains no SQL/constraint names.
- [x] 10.5 Confirm no `pom.xml`, `src/main/resources/application.yml`, Flyway migration, or product-write-path change was made during implementation; verify via `git diff --name-only` showing none of those files changed.

## 11. TDD REFACTOR: Clean Up and Keep Green

- [x] 11.1 Refactor for DRY/SOLID: a single write-path lookup, no duplicated `@SQLRestriction` predicate, no dead code, no unused imports, clear descriptive names; verify `mvn test` (unit) passes and a code review shows no duplication.
- [x] 11.2 Record TDD red/green evidence (each new test observed failing before its implementation, then passing) in the change's progress notes / `reports/`; verify the evidence note exists and lists each new test with its RED and GREEN outcome.
- [x] 11.3 Run the targeted unit tests (`BrandServiceTests`, `BrandControllerTests`, `GlobalExceptionHandlerTest`) and confirm all GREEN with pristine output (no errors/warnings); verify via the Surefire summary showing 0 failures and 0 errors.

## 12. Review and Update Existing Unit Tests (MANDATORY)

- [x] 12.1 Review all existing unit/integration tests affected by the behaviour changes (`BrandServiceTests`, `BrandControllerTests`, `BrandControllerEndpointsTests`, `ProductRepositoryTests`, `BrandRepositoryTests`, `GlobalExceptionHandlerTest`, and the shipped `patchSoftDeleted_shouldReturn404` contract) and update any assertions broken by the sanitized `data_integrity` message or the PATCH locking read; verify `mvn test` passes with no stale assertions.
- [x] 12.2 Confirm the shipped `patchSoftDeleted_shouldReturn404` contract still holds (sequential PATCH on a deleted brand → `404`) and no existing test asserts the old unsanitized `data_integrity` message; verify by running the affected tests and inspecting their assertions.
- [x] 12.3 Confirm no test was deleted or weakened to make the suite green; verify via `git diff` on test files showing only additive or updated assertions.

## 13. Run Unit Tests and Verify Database State (MANDATORY)

- [x] 13.1 Prepare the test environment: ensure Postgres/LocalStack are up (from `make init`), capture a pre-test database baseline (row counts for `brands`, `products`, `brand_images`, `brand_types`, and `flyway_schema_history`), and document the exact test commands; verify the baseline is recorded in the report.
- [x] 13.2 Run targeted unit tests first (`mvn test -Dtest=BrandServiceTests,BrandControllerTests,GlobalExceptionHandlerTest`) and confirm failures are resolved with no new regressions in the targeted scope; verify the Surefire summary (passed/failed/skipped) is captured.
- [x] 13.3 Run the full suite `mvn verify` (Surefire unit + Failsafe endpoint/repository integration tests in `integration-test`/`verify`; Surefire excludes `com/example/demo/integration/**/*`, so `mvn test` alone does NOT run them); record total counts, failures, runtime and any flaky behaviour; verify `mvn verify` exits 0 and the Failsafe summary shows the integration tests ran.
- [x] 13.4 Record the honest coverage reality: the POM declares two separate JaCoCo agents (`jacoco-initialize` = `prepare-agent`, `jacoco-initialize-integration` = `prepare-agent-integration`) and two separate reports (`report`, `report-integration`), with NO `jacoco:merge` and NO `jacoco:check`, so `mvn verify` does NOT merge unit+integration coverage, does NOT enforce the 90% threshold, and cannot fail on coverage; generate the reports (`mvn site`), read the two HTML reports separately, confirm `target/jacoco-it.exec` is non-empty (Failsafe declares its own literal `argLine` instead of extending `${argLine}`), and record the measured numbers and their source — do NOT claim the build enforces the threshold; verify the recorded numbers and the "no merge / no check" finding appear in the report.
- [x] 13.5 Verify post-test database state against the pre-test baseline and restore any unintended mutations (document restoration actions); verify the pre/post comparison in the report shows matching counts and "State restored: Yes".
- [x] 13.6 Create the unit-test verification report at `specs/<change-name>/reports/YYYY-MM-DD-step-N+1-unit-test-and-db-verification.md` following the schema report template (commands executed, unit test results, database pre/post comparison, cleanup actions, outcome); verify the file exists at that path with all sections filled.
- [x] 13.7 Mark Step N+1 complete only after unit tests pass (or approved exceptions are documented), database state is verified/restored, and the report file exists; verify the checkbox is ticked only after 13.1–13.6 are satisfied.

## 14. Manual Endpoint Testing with curl (MANDATORY) - AGENT MUST EXECUTE

- [x] 14.1 AGENT MUST EXECUTE: ensure the backend server is running (`make run` / `mvn spring-boot:run`) and the database connection is active, and note the current database state; verify the server responds on `localhost:8080` (e.g., actuator health) and the DB is reachable.
- [x] 14.2 AGENT MUST EXECUTE: test `DELETE /api/brands/{id}` for a live unreferenced brand → `200` with `DataResponse<RemoveBrandResponse>` (no audit fields), then recreate the deleted record with its original values to restore database state; verify the curl status/body is captured and the brand row is restored.
- [x] 14.3 AGENT MUST EXECUTE: test `DELETE /api/brands/{id}` for a non-existent id and for an already-soft-deleted id → `404`; verify the curl responses are `404` with the standard error body.
- [x] 14.4 AGENT MUST EXECUTE: test `DELETE /api/brands/{id}` for a brand referenced by a live product → `409` (field `general`) and confirm the brand is still retrievable (nothing written); verify the curl response is `409` and a follow-up `GET` returns `200`.
- [x] 14.5 AGENT MUST EXECUTE: test `DELETE /api/brands/{id}` with a non-numeric id → `400` (field `id`); verify the curl response is `400`.
- [x] 14.6 AGENT MUST EXECUTE: test `PATCH /api/brands/{id}` on a soft-deleted brand → `404` with no write (and confirm `deleted_at` stays non-null); verify the curl response is `404` and the DB check confirms no mutation.
- [x] 14.7 AGENT MUST EXECUTE: test error cases (validation errors, `404`) and verify the error response format matches the API specification; verify the captured responses match the `ErrorResponse` shape.
- [x] 14.8 AGENT MUST EXECUTE: restore database state after all CREATE/UPDATE/DELETE curl operations (recreate deleted brands, revert any updates) and confirm the database matches the pre-test state (table row counts, Flyway state, backend server state); verify the pre/post table in the report shows matching counts.
- [x] 14.9 AGENT MUST EXECUTE: create the manual endpoint testing report at `specs/<change-name>/reports/YYYY-MM-DD-step-N+1-manual-curl-verification.md` following the schema report template (pre-test state, each curl command + response + DB-after + restored, restoration/post-test state table); verify the file exists at that path with all curl commands, responses and cleanup actions documented.
- [x] 14.10 AGENT MUST EXECUTE: mark Step N+2 complete only after all curl tests pass, database state is restored, and the report file exists; verify the checkbox is ticked only after 14.1–14.9 are satisfied.

## 15. Update Technical Documentation (MANDATORY)

- [x] 15.1 Update `docs/backend-standards.md`: (a) the referential guard under an exclusive row lock and concurrent deletes → one `200`/one `404`; (b) the new rule that every write path loading a soft-deletable resource for update MUST use the same exclusive locking read as its delete path, a write losing to a committed soft-delete MUST resolve to `404`, and no write path may ever clear `deleted_at` (`@DynamicUpdate` as backstop); (c) the sanitized `data_integrity` message; verify the three items appear in the "Soft-Delete Convention" / "Error Handling" sections and the doc remains in English.
- [x] 15.2 Update `docs/data-model.md`: logical deletion, the live-product guard, `deleted_by` unpopulated, no cascade to children (`brand_images`/`products`), `fav_user_brands.brand_id` WITHOUT an enforced FK (correct the ERD label `int brand_id FK "NOT NULL"` and the "Fav User Brands" relationship text to state it is a schema-only reference with no enforced foreign key), and that PATCH/DELETE share the row lock; verify the FK label is corrected in both the ERD and the prose and the doc remains in English.
- [x] 15.3 Add/verify JavaDoc on every new/changed public member: `BrandService.deleteById`, `BrandServiceImpl.deleteById` (guard order, shared locking read, `409` rationale, never-clear-`deletedAt` invariant), `BrandRepository.findByIdForUpdate`, `ProductRepository.existsByBrandId`, `RemoveBrandResponse`, the `BrandApi` DELETE mapping, and the sanitized `GlobalExceptionHandler` handler; verify JavaDoc is present on each and describes purpose/parameters per `docs/backend-standards.md` "Code Documentation".
- [x] 15.4 Confirm documentation updates follow `docs/documentation-standards.md` (English only, consistent structure, report which files changed); verify a short summary of the changed doc files is recorded.

## 16. §12 OpenSpec/Documentation Updates & §14 Definition of Done

- [x] 16.1 Verify all OpenSpec artifacts for this change are present and consistent per §12: `proposal.md`, `design.md` (decisions D1–D9), `tasks.md`, `specs/brands-management/spec.md` (delete requirement with all scenarios, `409` + sanitized `data_integrity` fallback in the error-taxonomy requirement, PATCH extended with the never-clear-`deletedAt` invariant), and `specs/products-management/spec.md` (creation-time restatement + accepted stale-reference scenarios); verify each file exists and its content matches the implemented behaviour by file inspection.
- [ ] 16.2 Walk the §14 Definition of Done checklist and confirm every item: `200` + `DataResponse<RemoveBrandResponse>`; `404` for missing/already-deleted/`404`-over-`409`; `409` with zero writes for a live product; `200` when only soft-deleted products reference; `200` with `brand_images`; `400` for a non-numeric id (no service call); row never physically deleted (`deleted_at` set, `modified_at` refreshed, `deleted_by` NULL); two concurrent deletes → one `200`/one `404` (smoke + deterministic lock test), never `500`; PATCH-vs-DELETE → `404`, nothing written, `deleted_at` still non-null; `update` uses `findByIdForUpdate` and never `findById`; `@DynamicUpdate` on `Brand`; no code path assigns null to `deletedAt`; `RemoveBrandResponse` created; `BrandApi` documents `200`/`400`/`404`/`409` (no `204`) and the PATCH `404` concurrent case; `existsByBrandId` + `findByIdForUpdate` added and covered by repository tests; `deleteById` implemented with the documented order; `GlobalExceptionHandler` sanitized and tested; all tests green under `mvn verify`; coverage ≥90% verified manually from the separate JaCoCo reports and recorded (no claim that `mvn verify` merges coverage or enforces the threshold); no new migration / `pom.xml` / `application.yml` change; only entity change is `@DynamicUpdate`; no product write-path change; docs + both specs updated; JavaDoc complete; manual curl report under the change's `reports/`; no dead code / duplicated predicate / unused imports; formatting/static-analysis gates pass; verify a completed DoD checklist with evidence for each item is recorded in the change's progress notes / `reports/`.
- [x] 16.3 Confirm no forbidden changes: `git diff --name-only` shows no `pom.xml`, `src/main/resources/application.yml`, Flyway migration (`flyway/**`), or product-write-path (`ProductServiceImpl` / `ProductController` / `ProductApi` / `Product` entity) modifications, and no `git commit` was created; verify the diff output and `git log` show no new commit on the feature branch.
- [x] 16.4 Confirm formatting/static-analysis gates pass (spotless `apply`, modernizer, spotbugs, duplicate-finder run during `mvn verify`'s `validate`/`process-resources` phases) and there are no unused imports or dead code; verify `mvn verify` exits 0 with no gate failures and a clean `git diff` review.
