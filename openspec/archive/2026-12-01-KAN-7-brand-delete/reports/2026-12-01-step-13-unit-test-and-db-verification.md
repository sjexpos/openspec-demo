# Step 13 Report - Unit Tests and Database Verification

- Date: 2026-12-01
- Change: 2026-12-01-KAN-7-brand-delete
- Agent: opsx-apply

## Commands Executed

- `make init` (exit 0; dev DB `demo_kan7branddelete` + test DB `tests_kan7branddelete` migrated, Flyway 0.1.0 + 0.1.1, LocalStack stacks created, `env.properties` generated)
- `mvn test -Dtest=BrandServiceTests -DfailIfNoTests=false` (baseline before changes: 12 passed)
- `mvn test -Dtest='BrandServiceTests,BrandControllerTests,GlobalExceptionHandlerTest' -DfailIfNoTests=false` (targeted, repeatedly during RED/GREEN)
- `mvn verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false "-Dit.test=ProductRepositoryTests,BrandRepositoryTests" ...` (targeted repository tests via Failsafe)
- `mvn verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false "-Dit.test=BrandControllerEndpointsTests" ...` (targeted endpoint tests via Failsafe)
- `mvn test` (full unit suite)
- `mvn verify` (full suite with all static-analysis gates)
- `mvn site` (JaCoCo HTML/XML reports for manual coverage verification)
- `mvn verify -DskipTests -Djacoco.skip=true` (gate-only re-check: spotless/modernizer/duplicate-finder/spotbugs)

## Unit Test Results

- Targeted tests: 37 passed, 0 failed, 0 skipped (`BrandServiceTests` 18, `BrandControllerTests` 13, `GlobalExceptionHandlerTest` 6)
- Full unit suite (`mvn test`, Surefire): 221 passed, 0 failed, 0 skipped
- Full suite (`mvn verify`, Surefire + Failsafe): unit 221 passed; integration (Failsafe) 108 passed, 0 failed, 0 skipped; total 329 passed
- Runtime: full `mvn verify` 01:26 min; BUILD SUCCESS
- Notes: no flaky behaviour observed. The two new sequential PATCH tests (`patchAfterCommittedDelete`, `patchLiveBrand`) passed both before and after the fix — recorded as regression guards, not as RED evidence. RED evidence for every other new test is recorded in `apply-progress.md` (TDD table).

## TDD Red/Green Evidence (summary)

- Service (6 new): first observed RED as test-compilation `cannot find symbol` (`findByIdForUpdate`, `existsByBrandId`, `deleteById`); after minimal stubs, RED as `UnsupportedOperationException` / `NotFoundException` (update still on `findById`); GREEN after implementation — 18/18 pass.
- Controller (4 new): RED as `405` (no DELETE route); GREEN after `BrandApi` + `BrandController` — 13/13 pass.
- Handler (1 new): RED as raw SQL echoed in `data_integrity` message; GREEN after sanitization — 6/6 pass.
- Repository (4 new): RED for the missing members observed via the service-test compilation failure (same missing symbols); tests passed on first run after the derived queries were added (deviation recorded honestly in `apply-progress.md`).
- Endpoint (13 new test methods): 11 DELETE tests RED as `405`; `patchBlockedByExternalLock` RED as `200` (pre-fix resurrection window proven); GREEN after implementation — 29/29 pass.

## Coverage Reality (measured, not claimed)

- The POM declares two separate JaCoCo agents (`jacoco-initialize` = `prepare-agent`, `jacoco-initialize-integration` = `prepare-agent-integration`) and reports only under `<reporting>` (`report`, `report-integration`). There is NO `jacoco:merge` and NO `jacoco:check`. Therefore `mvn verify` does NOT merge unit+integration coverage, does NOT enforce the 90% threshold, and cannot fail on coverage. Verified by POM inspection.
- `target/jacoco.exec` exists and is non-empty (2,965,115 bytes) — unit coverage captured.
- `target/jacoco-it.exec` does NOT exist — Failsafe declares its own literal `argLine` instead of extending `${argLine}`, so the integration agent never wrote data. Confirmed by filesystem check.
- `mvn site` generated only `target/site/jacoco` (unit). No `jacoco-it` report directory exists, so no merged number can be computed.
- Measured unit-only coverage from `target/site/jacoco/jacoco.xml`: LINE 509/678 = 75.1%, BRANCH 251/887 = 28.3%, INSTRUCTION 3407/10052 = 33.9%. The repo-wide 90% bar is NOT met by unit tests alone, and a merged unit+integration number cannot be produced (missing IT exec). This is a pre-existing build-config condition, not a regression of this change.
- Change-scoped coverage (unit tests alone, from `target/site/jacoco/jacoco.csv`): `BrandServiceImpl` 100% instruction/branch/line/method (227/227, 26/26, 66/66, 11/11); `BrandController` 100% (223 instr, 87 lines); `RemoveBrandResponse` 100%; `ConflictException` 100%; `GlobalExceptionHandler` 89.8% instruction / 87.5% line (2 missed methods belong to unrelated handlers); `Brand` entity misses are Lombok-generated `equals/hashCode` boilerplate exercised by integration runs (unmeasured). The new behaviour is therefore fully covered by the new tests.

## Database State Verification

- Pre-test baseline (test DB `tests_kan7branddelete`, before `mvn verify`):
  - `brands`: 0
  - `products`: 0
  - `brand_images`: 0
  - `brand_types`: 0
  - `flyway_schema_history`: 2
- Post-test validation (same queries after `mvn verify`):
  - `brands`: 0
  - `products`: 0
  - `brand_images`: 0
  - `brand_types`: 0
  - `flyway_schema_history`: 2
- State restored: Yes
- Restoration actions: none required — every integration test cleans up in its own teardown (native-SQL child-before-parent deletes); post-test counts match the pre-test baseline exactly.

## Outcome

- Step 13 status: PASS
- Blocking issues: none. One honest limitation recorded: repo-wide ≥90% coverage cannot be verified (unit-only 75.1% line; integration exec missing so no merged number exists). Change-scoped classes are at ~100% on unit tests alone.
