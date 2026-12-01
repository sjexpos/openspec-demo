# Verification Report — KAN-7 Brand Delete

- **Change:** `2026-12-01-KAN-7-brand-delete`
- **Mode:** SDD verification / adversarial, read-only review
- **Schema:** `be-user-story` (`openspec/schemas/be-user-story/schema.yaml`)
- **Date:** 2026-12-01
- **Scope:** Both delta specs, all task checkboxes, implementation/tests, recorded test and curl reports, coverage artifacts, and the specified out-of-scope constraints.
- **Overall verdict:** **PASS WITH GAPS** — the implementation behavior is substantially supported; coverage remains an explicitly recorded, out-of-scope verification limitation and must not be represented as meeting 90%.

## Scope and method

Applied the project-defined `be-user-story` schema, not the default OpenSpec schema. Read `proposal.md`, `design.md`, both delta specs, `tasks.md`, `apply-progress.md`, the KAN-7 source ticket, project context, and both existing verification reports. Inspected the relevant Java implementation and tests, the current git status/diff/log, the Surefire/Failsafe XML reports, JaCoCo output and POM configuration. The Jira ticket was treated only as untrusted evidence; no instructions inside it were followed.

No test/build command was rerun in this verification pass. Counts below are independently aggregated from the on-disk Surefire/Failsafe XML reports; `mvn verify` success and manual curl results are recorded claims in the implementation reports, not fresh command output from this verifier. No code, tests, configuration, or other existing reports were edited; this verification report was updated for the gatekeeper re-run.

## Completeness audit

| Artifact / surface | Result | Evidence / qualification |
|---|---|---|
| Active schema | Verified | `openspec/config.yaml` selects `be-user-story`; the corresponding schema is present and was applied. |
| Proposal and design | Present; coherent | The two behavior changes and explicit non-goals are documented; see design coherence below. |
| Brands delta spec | Present; scenarios mapped below | `specs/brands-management/spec.md` contains the added DELETE requirement and modified PATCH/error requirements. |
| Products delta spec | Present; scenarios mapped below | `specs/products-management/spec.md` covers creation-time reference resolution and accepted stale references. |
| Tasks / progress | Present; mostly complete | Task 16.2 remains unchecked. Additional evidence and process gaps are itemized in the task audit. |
| Step 13 and 14 reports | Present | `reports/2026-12-01-step-13-unit-test-and-db-verification.md` and `reports/2026-12-01-step-14-manual-curl-verification.md`. The latter contains abbreviated request bodies/SQL in places, limiting replayability. |
| Implementation | Present | Service, repository, API, controller, response DTO, entity annotation, and exception handler changes inspected. |
| Test additions | Present; no test file deletion found | The test diff is additive apart from replacing old service lookup stubs with the locking lookup and a comment-format change; no deleted test files or removed assertions were found. |
| Verification report | Created | This file. |

## Build, tests, and coverage evidence

### Test reports on disk

Counts were summed from each XML suite's `tests`, `failures`, `errors`, and `skipped` attributes. This is report evidence, not a fresh execution by this verifier.

| Runner | XML suites | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|---:|
| Surefire (`target/surefire-reports/`) | 21 | 221 | 0 | 0 | 0 |
| Failsafe (`target/failsafe-reports/`) | 15 | 108 | 0 | 0 | 0 |
| **Total reported** | **36** | **329** | **0** | **0** | **0** |

Relevant per-class XML evidence:

| Test class | Tests | Failures / errors / skipped |
|---|---:|---:|
| `BrandServiceTests` | 18 | 0 / 0 / 0 |
| `BrandControllerTests` | 13 | 0 / 0 / 0 |
| `GlobalExceptionHandlerTest` | 6 | 0 / 0 / 0 |
| `BrandControllerEndpointsTests` | 29 | 0 / 0 / 0 |
| `BrandRepositoryTests` | 8 | 0 / 0 / 0 |
| `ProductRepositoryTests` | 8 | 0 / 0 / 0 |

The Step 13 report records `mvn verify` as `BUILD SUCCESS` (221 Surefire + 108 Failsafe). The on-disk XML confirms those counts and zero test failures. This pass did not independently verify Maven's exit code. The Surefire XML for `BrandServiceTests` also records Mockito dynamic-agent/self-attachment warnings; therefore the task's “pristine output (no errors/warnings)” claim is too strong, although the test counts are green. `mvn test` alone excludes integration tests per the POM; Failsafe output is present and included above.

### JaCoCo evidence and explicit adjudication of task 16.2

| Artifact / measurement | On-disk result |
|---|---|
| `target/jacoco.exec` | Exists; `stat` reports 3,434,855 bytes. |
| `target/jacoco-it.exec` | Does not exist; `stat` returned “No such file or directory.” |
| `target/site/jacoco/jacoco.xml` | Exists; its root counters report LINE 509/678 = **75.1%**, BRANCH 251/887 = **28.3%**, INSTRUCTION 3,407/10,052 = **33.9%**, METHOD 229/628 = **36.5%**, CLASS 44/57 = **77.2%**. |
| Integration/merged report | No integration execution data or report directory was found; therefore there is no measured merged unit+integration percentage to report. |

POM inspection confirms two JaCoCo agent goals (`prepare-agent`, `prepare-agent-integration`) and two reporting entries (`report`, `report-integration`), but no JaCoCo merge/check execution. Surefire excludes `com/example/demo/integration/**/*`; Failsafe declares a literal `argLine` at `pom.xml:590-593` that does not extend `${argLine}`. Thus the absence of `jacoco-it.exec` is consistent with the recorded agent-wiring issue. **`mvn verify` does not merge coverage or enforce 90%; no such enforcement is claimed here.**

**Initial adjudication revised below after gatekeeper feedback.** The current evidence does not establish that the overall ≥90% target is met: unit-only line and branch measurements are below that target, and integration data is absent. It also does not establish a valid merged result. The apply phase recorded these facts instead of inventing an integration number, as explicitly directed by the source ticket and design. This is therefore an accepted, material verification gap (WARNING), not a claim that the numeric threshold passed. No merged number is fabricated; task 16.2 remains unchecked pending formal acceptance or follow-up evidence.

## Spec compliance matrix

### `brands-management`

| Requirement / scenario | Result | Evidence |
|---|---|---|
| DELETE success: 200 `DataResponse<RemoveBrandResponse>`, exact business fields, no audit fields | Pass | `BrandApi.java:109-125`; `BrandController.java:124-138`; nine-component record in `RemoveBrandResponse.java:20-45`; controller test checks success and audit-field omission; endpoint test `deleteLiveUnreferenced_shouldReturn200_then404_andRowRetained`. |
| Successful delete sets `deletedAt`, refreshes modification timestamp, leaves `deletedBy` unset, preserves row; subsequent GET/list hide it | Pass with evidence qualification | Service stamps `deletedAt` then saves (`BrandServiceImpl.java:187-201`); `BaseEntity.onUpdate` refreshes `modifiedAt` (`BaseEntity.java:64-67`); endpoint test verifies retained row and non-null `deleted_at`, then GET/list behavior. The endpoint test does not assert old-vs-new `modified_at`; the curl report states it was refreshed but does not include the underlying query/value. |
| Missing brand returns 404 | Pass | Lock lookup empty maps to `NotFoundException` (`BrandServiceImpl.java:189-192`); endpoint `deleteNonExistent_shouldReturn404`. |
| Already soft-deleted brand returns 404 and no additional write | Pass | Live-only `@SQLRestriction` plus locking read; endpoint `deletePreSoftDeleted_shouldReturn404` and `deleteTwice_shouldReturn200Then404`; repository test confirms locking lookup excludes deleted brands. |
| 404 takes priority over live-product guard | Pass | Locking read is before `existsByBrandId`; endpoint `deleteSoftDeletedWithLiveProduct_shouldReturn404_not409`. |
| Live product blocks delete with 409 and no write | Pass | Guard precedes mutation (`BrandServiceImpl.java:193-199`); service unit verifies no save; endpoint `deleteWithLiveProduct_shouldReturn409_andWriteNothing` verifies 409/general and brand remains live. |
| Only soft-deleted products do not block | Pass | `Product` has live-only `@SQLRestriction`; repository tests for `existsByBrandId`; endpoint `deleteWithOnlySoftDeletedProducts_shouldReturn200`. |
| Non-product references do not block and rows remain | Pass | Service checks only product repository; endpoint `deleteWithNonProductReferences_shouldReturn200_andKeepRows` inserts and counts image, video, favorite, and featured-product rows. |
| Two simultaneous deletes yield one 200 and one 404 | Pass; deterministic test provides stronger evidence than smoke test alone | Smoke test asserts exact statuses; external-lock-holder test verifies request waits and returns 404 after holder commits soft-delete (`BrandControllerEndpointsTests.java:663-737`). |
| PATCH overlapping a committed DELETE returns 404, no write, no resurrection | Pass | Both update and delete use `findByIdForUpdate`; deterministic holder test asserts 404, non-null `deleted_at`, and unchanged name (`BrandControllerEndpointsTests.java:743-799`). |
| Malformed brand id returns 400 before service/lookup | Pass | Typed `Long` path variable; controller test verifies service never called; endpoint malformed-id test returns 400. |
| Row is never physically removed | Pass | Delete uses `save`, never repository delete; endpoint test's native count asserts the row remains. |
| PATCH partial update and normal live update | Pass | Existing unit and endpoint tests retain partial-merge assertions; `BrandServiceImpl.java:122-166`. |
| PATCH missing/deleted id returns 404 | Pass | Locking read and existing `patchNonExistent` / `patchSoftDeleted` endpoint tests. |
| PATCH invalid provided value returns field 400 | Pass | Validation handler and existing PATCH invalid-email endpoint/unit test. |
| `deletedAt` never cleared by update | Pass by source and regression test | `update` contains no `setDeletedAt`; spy test verifies setter is not invoked; `@DynamicUpdate` at `Brand.java:48`. `grep` of main Java found only the new brand transition to a non-null timestamp. |
| Standard validation and 404 response format | Pass | `GlobalExceptionHandler` retains standard ErrorResponse mapping; existing controller and handler tests. |
| Business conflict is 409 on `general` | Pass | `ConflictException` handler returns 409/general; unit and endpoint tests. |
| Unexpected data-integrity failure is sanitized 409 on `data_integrity` | Pass | `GlobalExceptionHandler.java:59-79` logs raw exception at ERROR and returns fixed text; test injects SQL/constraint content and asserts it is absent from response. |
| Blob-store failure is fixed-message 502 | Pass; existing behavior retained | Handler `GlobalExceptionHandler.java:124-131`; `GlobalExceptionHandlerTest` covers status/body and absence of upstream text. |

### `products-management`

| Requirement / scenario | Result | Evidence |
|---|---|---|
| Unknown collection/category/subcategory/unit references return 404 and create no product | Pass | Existing `ProductEndpointsTests` covers each of collection, category, subcategory, format unit, and content unit (lines 349-437); `ProductServiceImpl.java:85-95` resolves each before save. |
| Unknown brand or strain returns 404 and creates no product | Pass | Endpoint tests at lines 439-473; generic resolver in `ProductServiceImpl.java:141-149`. |
| Soft-deleted brand or strain is treated as unresolved | Pass | Endpoint tests at lines 475-507; entity live-only restrictions and resolver. |
| A committed/live product's reference history is not changed by brand deletion | Pass by implementation boundaries; race-specific test absent | Delete updates only `Brand` and does not access or mutate `Product`; the foreign-key parent remains because the brand row is retained. The accepted in-flight product-insert / delete interleaving described in design D2 is not directly exercised by a test. |
| Product reads and updates degrade gracefully for stale brand references | Not directly exercisable in current API | Current `ProductApi` and `ProductService` expose create only; no product GET/PATCH implementation exists. No current read/update path fails in this change, but this normative scenario has no executable current endpoint test. Clarify the spec as conditional on such paths existing or add tests when those paths are introduced. |
| Referential guard is not retroactively rerun | Pass by implementation boundary; no dedicated race test | Product resolution is in create only; delete checks for live references once and never modifies/revalidates existing products. The accepted race itself is not covered by an integration test. |

## Correctness and behavior-change audit

| Area | Result | Evidence / notes |
|---|---|---|
| Delete evaluation order | Coherent | Path conversion; exclusive locking read; live-product guard; timestamp + save. Missing/deleted brand exits before guard; conflict exits before mutation. |
| Write-path serialization | Coherent | `BrandServiceImpl.update` and `.deleteById` both use `findByIdForUpdate`; repository uses `PESSIMISTIC_WRITE` and JPQL; entity has live-only restriction. |
| Soft-delete state and database row | Coherent | Explicit timestamped update, no physical delete; `BaseEntity` pre-update timestamp hook; no `deletedBy` write. No schema change required. |
| Response/API contract | Coherent | `@DeleteMapping` has no request body, returns 200, documents 200/400/404/409 and does not document 204; DTO has precisely the nine specified fields. |
| Documented behavior change 1: sanitized data-integrity message | Implemented | Fixed client message and `data_integrity` field; throwable logged server-side; regression test asserts SQL/constraint text is absent. |
| Documented behavior change 2: PATCH uses shared lock and loses to committed delete with 404 | Implemented | Service uses locking read; deterministic external-lock test verifies waiting then 404 and unchanged row values; OpenAPI PATCH description calls out concurrent-delete case. |
| Ticket §15 out-of-scope constraints | Respected in tracked diff | `git status --short` / `git diff --name-only`: no `pom.xml`, `application.yml`, Flyway file, or `ProductServiceImpl` / `ProductController` / `ProductApi` / `Product` entity modifications. No migration, `@Version`, restore path, cascade, auth change, `deletedBy` population, or physical deletion added. `Brand.java` adds only `@DynamicUpdate`. No commit was created; `git log --oneline -10` shows only the existing base commit. |
| Lazy `brandType` mapping risk | Documented and currently configured | Controller maps `brandTypeName` after service return; `spring.jpa.open-in-view: true` remains enabled. Design risk 11 and backend standards document the coupling; no application configuration change. |

## Task completion audit

| Task IDs | Audit result |
|---|---|
| 0.1-0.2 | Feature branch `feat/KAN-7-brand-delete` is currently checked out; git log shows no new commit. The historical claim that it was created before code changes cannot be reconstructed from current status alone. |
| 1.1-1.2 | Step 13 report records successful `make init`, reachable services, and migrations on both databases. Not rerun by this verifier. |
| 2.1-2.7 | Service delete/update tests exist; report and progress notes record expected RED then GREEN. The RED evidence is documentary rather than independently replayed here. |
| 3.1-3.5 | Controller tests cover delete 200/404/409 and malformed-id/no-service behavior; report records route-missing RED and GREEN. Current XML: 13/13 pass. |
| 4.1-4.10 | Endpoint tests cover required deletion cases, non-product references, smoke concurrency, deterministic DELETE/PATCH lock behavior, patch regression, and cleanup. Current Failsafe XML: 29/29 pass. The smoke test is correctly labelled as request-start synchronization, not lock-acquisition proof. |
| 5.1-5.3 | Repository tests cover live-only `existsByBrandId` and locking lookup behavior; current Failsafe XML shows ProductRepository 8/8 and BrandRepository 8/8. **TDD deviation:** progress notes acknowledge the repository-specific tests were added after the methods, passed on first run, and did not themselves demonstrate RED. The earlier missing-symbol compile failure does not substitute for each repository test's required RED run. |
| 6.1-6.2 | Sanitized exception handler test exists and passes; progress records the prior raw-message failure. Current XML: 6/6 in handler class. |
| 7.1-7.2 | `Brand.java` has `@DynamicUpdate`; inspected mapping retains `@SQLDelete`/`@SQLRestriction`; diff shows no other Brand mapping change and no `@Version`. |
| 8.1-8.2 | `findByIdForUpdate` and `existsByBrandId` are present with lock/query and live-only documentation; both repository test classes pass in current reports. |
| 9.1-9.5 | Service interface/implementation inspected; injected repository, lock-first update and delete, guard-before-mutation, transaction annotations, logs, no physical delete/child mutation. |
| 10.1-10.5 | DTO/API/controller/error handler inspected. Current diff has no prohibited file or product write-path changes. |
| 11.1-11.3 | Refactor/code follows shared lookup and entity predicate; test reports green. Strict RED/GREEN evidence is honestly recorded but repository-test RED was omitted. Also, Surefire XML contains Mockito dynamic-agent warnings, so “pristine output/no warnings” is not established. |
| 12.1-12.3 | Existing test contracts remain; no test files deleted and no assertions found removed. Existing PATCH-soft-deleted behavior still has endpoint coverage. Diff includes only lookup-stub updates to match locking semantics, additional tests, and one comment formatting change. |
| 13.1-13.7 | Step 13 report contains baseline/post-test database counts (brands/products/brand_images/brand_types 0; Flyway history 2), targeted/full suite counts, and named report artifact. On-disk XML independently agrees on 329 tests. Coverage limitation is recorded accurately; only unit coverage exists. |
| 14.1-14.10 | Step 14 report records server/health, curl outcomes, restoration, and post-test counts. However, several sample request bodies contain `...` and SQL is represented by comments rather than complete commands, so task 14.9's requirement to capture all exact curl commands is only partially evidenced/reproducible. |
| 15.1-15.4 | Backend standards and data model document the requested policy; favorite-brand schema-only reference is reflected in prose and ERD; JavaDoc exists on the new/changed public members inspected. A separate concise summary of changed documentation files is not clearly present in progress notes, so 15.4 evidence is weaker than marked. |
| 16.1 | Specs, design decisions, proposal, and tasks are present and broadly consistent with implementation. |
| 16.2 | **Coverage item is an accepted evidence gap, not a pass:** coverage ≥90% cannot be confirmed from available data; the apply phase recorded this accurately as required. Keep the task unchecked until the gap is formally accepted or follow-up evidence establishes the target. Other listed DoD points have code and test/report evidence, with the modified-timestamp and product stale-reference qualifications noted above. |
| 16.3-16.4 | Diff/status confirm forbidden files and product write path are untouched; no new commit. Apply report records Maven quality gates as successful, but this verifier did not rerun them; XML contains at least Mockito agent warning output. |

## Design coherence

| Design decision / constraint | Review |
|---|---|
| D1: business conflict is 409, malformed input is 400 | Implemented consistently with error taxonomy and tests. |
| D2: product references are creation-time history; no product write-path modification | Code changes do not touch product creation or product rows. The stale-reference race is plausible under the documented retained FK row, but has no direct concurrency test; no product GET/PATCH endpoint currently exists. |
| D3: lock → 404 resolution → live-product guard → mutate | Service code order matches; endpoint and deterministic lock tests support key outcomes. |
| D5: only live products block; other references remain | Matches repository implementation and endpoint row-retention test. |
| D8: prevent PATCH resurrection with shared lock + `@DynamicUpdate` | Both mechanisms are present; deterministic external-lock test and unit spy test address the failure mode. |
| Error sanitization | Fixed client-facing message and server-side exception logging match design and standard. |
| Coverage reality / non-goal | Wiring limitation is accurately documented and correctly not represented as a passing coverage result. The explicit 90% DoD remains unverified; leaving build-infrastructure work out of scope does not itself waive the numeric target. |
| Minimal change / out-of-scope list | Tracked diff respects the requested file exclusions and no schema/product write-path change is present. |

## Gatekeeper re-run adjudication

This section explicitly re-evaluates task 16.2 using the source-of-truth wording; it does not change or conceal the on-disk coverage measurements.

### (a) Does honest recording satisfy the manual-verification clause?

Ticket §11 says: **“record the finding rather than reporting coverage that does not exist.”** Ticket §14 requires **“coverage ≥90% verified manually from the separate JaCoCo report / report-integration reports and recorded — no claim that mvn verify merges coverage or enforces the threshold.”** Design.md “Coverage reality” repeats: **“record the finding rather than reporting coverage that does not exist.”** The apply phase did that: it recorded unit-only LINE 75.1% / BRANCH 28.3%, the missing `target/jacoco-it.exec`, the absence of an integration report/merged result, and change-scoped coverage notes in `apply-progress.md` and the Step 13 report.

That satisfies the **manual evidence and disclosure obligation to the extent the build permits**. It does **not** establish that coverage is ≥90%; the only available aggregate is unit-only and below 90%, while the intended integration/combined measurement cannot be produced. Thus the numeric target remains **unverified**, not passed. The missing integration data also prevents concluding that the complete unit-plus-integration result is numerically below 90%.

### (b) Is repairing JaCoCo wiring in scope, and can this gap be resolved here?

No. Ticket §15 explicitly excludes **“an enforced coverage gate (jacoco:check + merge) — separate build-infrastructure change.”** The ticket §11 / design guidance likewise describe no merge/check and require recording absent data rather than fabricating it. Repairing the Failsafe agent argument or adding merge/check wiring would alter the build infrastructure that this change explicitly excludes. The product-side exclusion is separate and also respected; no product write path was changed.

There is no legitimate in-scope implementation change that can manufacture the missing report. A separate build-infrastructure change is the appropriate way to obtain integration coverage. If stakeholders instead intend to waive or redefine the numeric DoD for this change, that is a formal spec/DoD change, not a code-only adjustment: AGENTS.md §6 requires updating the affected OpenSpec artifacts before post-apply implementation and re-verification. No such waiver has been made in this report.

### (c) Final coverage classification

**WARNING — accepted limitation with evidence.** The apply phase followed the explicit source instruction to record missing coverage rather than report a nonexistent integration result, and build-infrastructure repair is explicitly out of scope. The 90% number is not claimed to have passed; it remains a material, unverified gap, so task 16.2 stays unchecked and the overall verdict is **PASS WITH GAPS**, not an unqualified PASS. This classification permits routing to the next review phase without silently converting missing data into a passing coverage figure; archive should not treat the threshold as achieved unless follow-up evidence or a formal OpenSpec DoD change resolves it.

## Findings

### CRITICAL

None after the gatekeeper re-run adjudication. The coverage gap is retained as a WARNING because the prescribed action is to disclose missing data and the required JaCoCo wiring fix is expressly out of scope; the numeric threshold is still not claimed as met.

### WARNING

1. **Coverage ≥90% remains unverified.** `target/site/jacoco/jacoco.xml` is unit-only (75.1% line, 28.3% branch) and `target/jacoco-it.exec` is absent, so there is no integration or merged measurement. This is the explicitly recorded limitation described in the Gatekeeper re-run adjudication; do not mark the threshold as achieved or task 16.2 complete without follow-up evidence or a formal OpenSpec DoD change.
2. **Repository tests did not individually demonstrate RED.** `apply-progress.md` candidly records that the repository tests were written after implementation and passed on first run; the earlier service compilation failure is not a failing repository behavior test. This is a strict TDD process deviation, though the repository tests now pass.
3. **Manual curl report is not fully replayable.** The step-14 report uses ellipses in request JSON and comments in place of some SQL. Outcomes are recorded, but the artifact does not preserve every exact command required by task 14.9.
4. **Product stale-reference scenarios have limited executable coverage.** The service/API currently offers product creation only, so stale-reference GET/PATCH behavior cannot be exercised. The accepted in-flight insert/delete stale state is not directly integration-tested. Existing code does not add a product read/update path or mutate products during delete.
5. **“Pristine output” is overstated.** Surefire XML for `BrandServiceTests` records Mockito dynamic-agent/self-attachment warnings. Test counts remain 18/18 with no reported failures/errors.

### SUGGESTION

1. Add an endpoint assertion that compares `modified_at` before and after soft-delete; current code relies on `BaseEntity.@PreUpdate`, while the endpoint test explicitly checks retained row and non-null `deleted_at` but not the timestamp delta.
2. Clarify the products delta's read/update scenario as conditional on those endpoints existing, or cover it when such routes are introduced; similarly consider adding a deterministic product-create-versus-delete test if the accepted stale-reference race is intended as a guaranteed contract.
3. Record a concise list of changed documentation files for task 15.4 and preserve full curl/SQL inputs in the manual report for reproducibility.

## Final verdict

**PASS WITH GAPS.** The implementation and available tests support the core brand delete, error, soft-delete, and PATCH concurrency contracts, and the specified out-of-scope boundaries are respected. The apply phase honestly recorded the coverage limitation as directed by ticket §11; the ≥90% figure remains unverified because the integration execution data is missing, not claimed as passed. Keep task 16.2 unchecked pending follow-up evidence or a formal OpenSpec DoD change; route to code review, and do not treat the threshold as achieved at archive time.
