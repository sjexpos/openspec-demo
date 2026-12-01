# Apply Progress — KAN-7 Brand Delete

- Date: 2026-12-01
- Agent: opsx-apply
- Branch: `feat/KAN-7-brand-delete` (created from `main`, no commits made)

## Tasks completed

Steps 0–15 fully executed and verified (tasks 0.1–15.4 marked `[x]` in `tasks.md`).
Step 16 partially complete: 16.1, 16.3, 16.4 verified `[x]`; 16.2 left `[ ]` for one honest reason (see Blockers).

## Tasks blocked (with exact reasons)

- 16.2 (Definition-of-Done walk): the DoD item "coverage ≥90% verified manually from the separate JaCoCo reports" cannot be confirmed. Measured reality: unit-only LINE 75.1% / BRANCH 28.3% (`target/site/jacoco/jacoco.xml`); `target/jacoco-it.exec` does not exist (Failsafe's literal `argLine` bypasses the IT agent) so no `report-integration` output exists and no merged number can be computed. Change-scoped classes are at ~100% on unit tests alone (`BrandServiceImpl` 100% instruction/branch/line/method; `BrandController` 100%; `RemoveBrandResponse`/`ConflictException` 100%). Enforcing repo-wide 90% would require testing unrelated code and fixing the build's JaCoCo wiring — explicitly out of scope (ticket §15, design Non-Goals). Left unchecked for the verify/code-review phases to adjudicate; everything else in 16.2 was walked with evidence (see DoD table below).

## Tests actually executed (real output, no fabrication)

- `make init` → exit 0. Postgres + LocalStack reachable; Flyway 0.1.0 + 0.1.1 on both DBs; `env.properties` generated with `db.dbname`, `testing.db.dbname`, `s3.bucket.assets`, `sqs.events.assets`.
- Targeted unit: `BrandServiceTests` 18/18, `BrandControllerTests` 13/13, `GlobalExceptionHandlerTest` 6/6 — pass.
- Full unit (`mvn test`, Surefire): 221 passed, 0 failed — BUILD SUCCESS.
- Full suite (`mvn verify`, Surefire + Failsafe): unit 221 + integration 108 = 329 passed, 0 failed — BUILD SUCCESS (01:26 min).
- Gate-only re-check (`mvn verify -DskipTests`): spotless apply, modernizer, duplicate-finder, spotbugs — BUILD SUCCESS.
- Manual curl (agent-executed, server `mvn spring-boot:run`, dev DB): DELETE 200 (no audit fields; `deleted_at` set, `modified_at` refreshed, `deleted_by` NULL) → DELETE 404 (missing + already-deleted) → DELETE 409 `general` + GET still 200 + `deleted_at` NULL → DELETE 400 `field=id` → PATCH-on-deleted 404 with `deleted_at` kept and name unchanged → validation/empty-body 400 shapes. DB restored to pre-test zeros afterwards.
- Post-`mvn verify` test-DB counts match the pre-test baseline exactly (brands/products/brand_images/brand_types 0, `flyway_schema_history` 2).

## TDD red/green evidence

| New test(s) | RED observed | GREEN after |
|---|---|---|
| Service `deleteById` ×3, `update`-locking ×3 | test-compilation `cannot find symbol` (`findByIdForUpdate`, `existsByBrandId`, `deleteById`); then `UnsupportedOperationException: deleteById is not implemented yet` / `NotFoundException` (update still on `findById`) | 18/18 pass |
| Controller DELETE ×4 | `405` (no route) | 13/13 pass |
| Handler sanitized `data_integrity` ×1 | raw SQL/constraint text echoed in message | 6/6 pass |
| Repository `existsByBrandId` ×2, `findByIdForUpdate` ×2 | missing-member compilation failure observed via the service tests (same symbols) — deviation: repo methods were added before the repo test files were written, so the repo tests passed on first run; recorded honestly, no failure invented | 8/8 + 8/8 pass |
| Endpoint DELETE ×11 | `405` (no route) | pass |
| Endpoint `patchBlockedByExternalLock` | `200` (pre-fix: PATCH raced past without a lock — resurrection window proven) | `404`, `deleted_at` kept, name unchanged |
| Endpoint `patchAfterCommittedDelete`, `patchLiveBrand` | n/a — already correct sequentially; kept as regression guards | pass |
| Endpoint smoke + `deleteBlockedByExternalLock` | `405`/`405,405` (route missing; determinism asserted post-fix) | one 200 + one 404; external-holder → 404 |

## Coverage findings

- POM has no `jacoco:merge`, no `jacoco:check`; `mvn verify` cannot fail on coverage and merges nothing. `target/jacoco.exec` non-empty (2.9 MB); `target/jacoco-it.exec` absent (Failsafe literal `argLine`). `mvn site` produced only `target/site/jacoco` (unit): line 75.1%, branch 28.3%. No claim that the build enforces any threshold. Change-scoped classes ~100% (see Step 13 report).

## Deviations from design.md

- None — implementation matches design: `@DynamicUpdate` only entity change; `findByIdForUpdate` with `PESSIMISTIC_WRITE` shared by update + delete; `existsByBrandId` live-only via `@SQLRestriction`; `deleteById` order locking-read → guard → mutate; `RemoveBrandResponse` (9 fields, no audit); `BrandApi` 200/400/404/409 (never 204) + PATCH 404 concurrent-delete doc; `GlobalExceptionHandler` fixed sanitized message + ERROR log; no `pom.xml`/`application.yml`/Flyway/product-write-path change.
- One TDD-order deviation (honest): repository methods landed before the repository test files (to unblock service-test compilation); RED for those members is evidenced by the earlier compilation failure, not by a failing repo test.

## DoD walk (§14, evidence per item)

- 200 + `DataResponse<RemoveBrandResponse>`: YES (unit, endpoint, curl).
- 404 missing / already-deleted / 404-over-409: YES (unit, endpoint, curl).
- 409 with zero writes for live product: YES (unit `save never()`, endpoint DB check, curl GET-still-200 + `deleted_at` NULL).
- 200 when only soft-deleted products reference: YES (endpoint).
- 200 with `brand_images` (+ videos, featured, fav): YES (endpoint, rows still present).
- 400 non-numeric, no service call: YES (controller `never()`, endpoint, curl `field=id`).
- Row never physically removed, `deleted_at` set, `modified_at` refreshed, `deleted_by` NULL: YES (endpoint native check, curl DB check).
- Concurrent deletes one 200/one 404, never 500: YES (smoke + deterministic external-holder test).
- PATCH-vs-DELETE 404, nothing written, `deleted_at` non-null: YES (deterministic test + curl).
- `update` uses `findByIdForUpdate`, never `findById`: YES (unit verifications + impl).
- `@DynamicUpdate` on Brand; no code path assigns null to `deletedAt`: YES (`git diff` shows only the annotation; unit spy test; grep).
- `RemoveBrandResponse` created; `BrandApi` 200/400/404/409 + PATCH 404 case: YES.
- `existsByBrandId` + `findByIdForUpdate` covered by repository tests: YES.
- `deleteById` documented order: YES (impl + unit order verifications).
- Handler sanitized + tested: YES.
- All green under `mvn verify`: YES (329 passed).
- Coverage ≥90% manually verified: NO — see Blockers (unit-only 75.1%; no IT exec; no merge gate).
- No migration/pom/yml change; only entity change `@DynamicUpdate`; no product write-path change: YES (`git diff --name-only`).
- Docs + both specs updated; JavaDoc complete: YES (specs were completed in earlier phases and match the implementation; docs edited in Step 15).
- Manual curl report under `reports/`: YES (two reports written).
- No dead code/duplicated predicate/unused imports; gates pass: YES (`mvn verify -DskipTests` BUILD SUCCESS; DRY single write-path lookup, live-only predicate only on entities).

## Remaining work for later phases

- Verify phase: adjudicate the coverage DoD item (recommend either accepting change-scoped ~100% or opening a build-infrastructure change for `jacoco:merge` + `jacoco:check` + Failsafe `argLine` fix).
- Code review + archive per the dependency graph.
