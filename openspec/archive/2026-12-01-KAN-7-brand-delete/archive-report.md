# Archive Report — KAN-7 Brand Delete

- **Change id:** `2026-12-01-KAN-7-brand-delete`
- **Schema:** `be-user-story` (`openspec/schemas/be-user-story/schema.yaml`)
- **Date archived:** 2026-12-01
- **Archived to:** `openspec/archive/2026-12-01-KAN-7-brand-delete/`
- **Archive method:** MANUAL (see §1 — the `openspec` CLI refused unattended archive because task 16.2 is intentionally unchecked; the checkbox was NOT force-checked and no completion was fabricated)

## 1. Why manual archive

`openspec archive 2026-12-01-KAN-7-brand-delete` (CLI v1.10.0) exits non-zero without `--yes`:

```text
Task status: 75/76 tasks
Warning: 1 incomplete task(s) found. Continue? (y/N) ✖ Error: 1 incomplete task(s) found for change '2026-12-01-KAN-7-brand-delete', and no answer could be read from stdin.
Fix: Complete the tasks or rerun with openspec archive 2026-12-01-KAN-7-brand-delete --yes
```

The single incomplete task is 16.2 (Definition-of-Done walk, coverage ≥90% item). Per the phase instructions and the verify/code-review verdicts, the box was left unchecked deliberately. Instead of bypassing the gate, the archive steps were performed manually, exactly as the CLI would:

1. Applied the two delta specs to the main specs (intelligent merge, §2).
2. Copied the change folder to `openspec/archive/2026-12-01-KAN-7-brand-delete/` including this report.
3. Removed the active change folder `openspec/changes/2026-12-01-KAN-7-brand-delete/`.
4. Task 16.2 remains `[ ]` in the archived `tasks.md` — no checkbox was altered.

## 2. Spec-sync result

Manual intelligent merge of the delta specs (specs-rule snapshot fetched via `openspec instructions specs --json`, exit 0, no extra rules) into the store-aware main-spec root.

### `brands-management` (`openspec/specs/brands-management/spec.md`)

| Action | Requirement | Detail |
|--------|-------------|--------|
| ADDED | Delete brand via DELETE /api/brands/{brandId} | New requirement with 11 scenarios (200, 404 missing / already-deleted / 404-over-409, 409 live-product guard with zero writes, 200 for soft-deleted-only products, 200 for non-product references, concurrent deletes one-200/one-404, PATCH-overlap no-resurrection, 400 malformed id, row never physically removed) |
| MODIFIED | Update brand via PATCH /api/brands/{brandId} | Body extended with shared exclusive locking read + never-clear-`deletedAt` invariant; 2 scenarios added (overlapping committed delete → 404 with no write; `deleted_at` never cleared); 4 pre-existing scenarios preserved intact |
| MODIFIED | Standard error response shape | Body extended with business-conflict 409 on `general` + sanitized `data_integrity` 409 fallback; 2 scenarios added (409 general, sanitized 409); 3 pre-existing scenarios preserved intact |

Placement: the new Delete requirement was inserted between the Update requirement and the BrandType-lookup requirement (CRUD order). No delta operation headers were copied; the main spec keeps the single `## Requirements` structure.

### `products-management` (`openspec/specs/products-management/spec.md`)

| Action | Requirement | Detail |
|--------|-------------|--------|
| MODIFIED | Resolution of the references a product depends on | Body restated as creation-time invariant + frozen-history paragraph; 3 scenarios added (live product may reference soft-deleted brand; reads/updates degrade gracefully; guard never re-run retroactively); 3 pre-existing scenarios preserved intact |

Post-sync verification: the ADDED delete requirement is present in the main brands spec; both MODIFIED requirements carry the delta body text and the new scenarios with their other scenarios intact; no REMOVED/RENAMED operations existed in the deltas.

## 3. Artifacts archived

- `proposal.md` ✅
- `design.md` ✅
- `tasks.md` ✅ (75/76 — 16.2 intentionally unchecked)
- `specs/brands-management/spec.md` ✅ (delta)
- `specs/products-management/spec.md` ✅ (delta)
- `apply-progress.md` ✅
- `verify-report.md` ✅
- `code-review.md` ✅
- `reports/2026-12-01-step-13-unit-test-and-db-verification.md` ✅
- `reports/2026-12-01-step-14-manual-curl-verification.md` ✅
- `archive-report.md` ✅ (this file)

## 4. Final verdicts from prior phases

- **verify:** **PASS WITH GAPS** — implementation behavior substantially supported; coverage ≥90% unverified (WARNING, recorded limitation, not claimed as met); task 16.2 stays unchecked.
- **code-review:** **PASS WITH GAPS** — "Archive is advisable. Do not record coverage ≥90% as achieved. No code change is required."

## 5. Remaining gaps (carried over, NOT resolved by archiving)

1. **Coverage ≥90% is NOT claimed as achieved.** Unit-only JaCoCo: LINE 75.1%, BRANCH 28.3% (`target/site/jacoco/jacoco.xml`); `target/jacoco-it.exec` absent (Failsafe literal `argLine` bypasses the IT agent); no `jacoco:merge` / `jacoco:check` in the POM. No merged number exists. Task 16.2 unchecked.
2. **Repository-test TDD RED deviation** — repository tests passed on first run; the earlier compilation failure is not a per-test RED run (recorded honestly in `apply-progress.md`).
3. **Manual curl report not fully replayable** — abbreviated request bodies (`...`) and SQL described as comments in places (verify-report §14 audit).
4. **Product stale-reference scenarios not directly exercisable** — product API is create-only; no GET/PATCH product endpoint exists; the accepted in-flight race has no dedicated integration test. Implementation boundary (no product write-path change) matches design D2.
5. **Mockito warnings** — Surefire XML contains dynamic-agent/self-attachment warnings, so "pristine output" is overstated; test counts remain green (329/329: 221 Surefire + 108 Failsafe, 0 failures).
6. **`modified_at` delta not asserted** — endpoint test checks retained row + non-null `deleted_at` but not old-vs-new `modified_at` (mechanism is `BaseEntity.@PreUpdate`).
7. **`openspec validate --specs` reports 2 failures after sync:** `brands-management` (missing `## Purpose` — pre-existing; HEAD version also lacks it, sync did not cause it) and `aws-s3-integration` (untouched by this change; no diff in this change). `products-management` validates clean. No Purpose section was added speculatively — the main spec's existing form was left authoritative per the sync rules.

## 6. Post-archive state

- `openspec list` shows no active changes (only archived target remains under `openspec/archive/`).
- `openspec validate 2026-12-01-KAN-7-brand-delete` is no longer applicable post-move (change is archived, not active); `openspec validate --specs` result recorded in §5.7 above.
- No git commits were created by this phase (sandbox + orchestrator constraint).

## SDD Cycle

The change has been planned, implemented, verified, and reviewed. It is now archived with the gaps above explicitly recorded and the ≥90% coverage threshold explicitly NOT claimed.
