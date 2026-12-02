# KAN-7: Delete Brand Endpoint — Technical Design

## Context

See `proposal.md` — Why, for the motivation (no supported brand-retirement path; operators resort to manual SQL).
This section records only the current codebase state that shapes the approach.

The Brands domain was delivered by KAN-6 (`openspec/archive/2026-08-05-KAN-6-brands-crud/design.md`): `Brand`
entity, `BrandRepository`, `BrandService`/`BrandServiceImpl`, `BrandApi`/`BrandController`, and the
`GET`/`POST`/`GET {id}`/`PATCH {id}` operations. `DELETE /api/brands/{id}` does not exist. Verified current state:

| Concern | Current codebase state |
|---|---|
| `Brand` entity | `@SQLDelete(sql = "UPDATE brands SET deleted_at = now() WHERE id = ?")` + `@SQLRestriction("deleted_at IS NULL")`, extends `BaseEntity` (`@PreUpdate` refreshes `modified_at` on every dirty flush) |
| `Product` entity | Same soft-delete pair; `@SQLRestriction("deleted_at IS NULL")` makes every JPA query over `Product` exclude soft-deleted rows automatically |
| Guard precedent | `ProductRepository.existsByOcpc(String)` — a derived `exists*` query that relies on `@SQLRestriction` instead of repeating the predicate (in-repo precedent for D-5) |
| Soft-delete service precedent | `DispensaryServiceImpl.deleteById`: `findById` → filter `deletedAt == null` → `setDeletedAt(now())` → `save` (the JVM-clock + `@PreUpdate` pattern D-6 adopts) |
| Error handlers | `GlobalExceptionHandler.handleConflict` (`ConflictException` → `409`, field `general`) and `handleArgumentTypeMismatch` (`MethodArgumentTypeMismatchException` → `400`, field `id`) already exist — no handler code changes |
| OSIV | `spring.jpa.open-in-view: true` (`src/main/resources/application.yml`); `docs/backend-standards.md` documents the delete-and-map path as OSIV-dependent |
| Database | `brands.deleted_at` and `brands.modified_at` already exist (Flyway `V0.1.0`); `fk_products_brands` has **no** `ON DELETE CASCADE`; **no** index exists on `products.brand_id` (PostgreSQL does not index FK referencing columns; `ddl-auto: none`) |
| Response envelope | `DataResponse<T>` record; `RemoveDispensaryResponse` is the seven-field remove-response precedent |

Constraints that drive every decision below: the project's Soft-Delete Convention
(`docs/backend-standards.md`) mandates `200 OK + DataResponse<Remove...Response>` for logical deletes, `409` for
referential-integrity guards, `400` only for malformed input, and `404` priority over `409`. The behavioral
contract (status surface, ordering, scenarios) is normative in
`specs/brands-management/spec.md` and `specs/products-management/spec.md` — this design does not restate it.

## Goals / Non-Goals

**Goals:**

- Implement `DELETE /api/brands/{id}` as *resolve → guard → soft delete* inside a single transactional unit of
  work, with the exact status surface `{200, 400, 404, 409}` and precedence defined by the specs.
- Enforce the referential guard ("brand used by at least one non-deleted product") as a first-match existence
  check on `ProductRepository`, reusing `Product`'s `@SQLRestriction` rather than duplicating the predicate.
- Keep the statement budget at **3 transactional + 1 mapping = 4** per successful request, with no eager
  fetching, no N+1, no count queries.
- Record the two accepted concurrency exceptions (check/retire window, overlapping duplicate DELETEs) and the
  index deferral as deliberate, documented contracts — not as defects to be fixed later in this change.
- Deliver via TDD with unit (service, controller, repository) and integration (endpoint) coverage, mirroring the
  existing Dispensary/Brand test patterns.

**Non-Goals:**

- No restore/undelete, no cascading delete of `brand_images`/`brand_videos`/`brand_featured_products`, no bulk
  delete or delete-by-filter, no authentication/authorization (none exists in the system).
- No change to existing `GET`/`POST`/`PATCH` brand operations, `Brand`, `BaseEntity`, `BrandRepository`,
  `GlobalExceptionHandler`, `ConflictException`, `NotFoundException`, `DataResponse`, or `ErrorResponse`.
- No `@Version` on any entity, no `@EntityGraph`/`JOIN FETCH` on `BrandRepository`, no lock, no isolation
  override, no retry, no affected-row arbitration (D-8/D-9/D-11).
- No Flyway migration and no index on `products.brand_id` (D-10).

## Decisions

Each decision carries its rationale and the alternatives considered. D-1 … D-11 are **closed** — the enriched
user story (`tmp/KAN-7-enriched-us.md`) resolved them, including the two reviewer-pass findings (D-8, D-11).

### D-1 — Brand in use → `409 Conflict` (FINAL; supersedes the ticket's "bad request")

**Decision:** A brand referenced by at least one non-deleted product is refused with `409 Conflict`
(`ConflictException`, error field `general`, message stating the brand is used by products). `400` survives in
exactly one case: a path value that cannot be bound to `Long` — non-numeric text **or** a value outside the
signed 64-bit range (e.g. `9223372036854775808`) — rejected by the existing `handleArgumentTypeMismatch`
before any brand lookup.

**Rationale:** `docs/backend-standards.md` (Soft-Delete Convention) mandates `409` for a referential-integrity
guard and reserves `400` for malformed input; `ConflictException` + `handleConflict` already produce the exact
error shape. The ticket's literal "bad request" predates the convention and is superseded by it — the project
standards are the single source of truth. Both binding failure modes (non-numeric and overflow) raise the same
`MethodArgumentTypeMismatchException`, so one existing handler covers the entire `400` scope with no new code.

**Alternatives considered:**
- *Literal ticket wording (`400` for brand-in-use)* — rejected: contradicts the project convention, would
  require new handler logic to produce, and misclassifies a business-state conflict as malformed input.
- *`422 Unprocessable Entity`* — rejected: outside the spec's status surface `{200, 400, 404, 409}`.

### D-2 — Success is `200 OK` + `DataResponse<RemoveBrandResponse>` (`204` deferred)

**Decision:** Success returns `200 OK` wrapping a new `RemoveBrandResponse` record with exactly
`id`, `name`, `description`, `email`, `stateLicense`, `brandTypeName`, `adminId` — never audit, lifecycle or
social fields.

**Rationale:** The Soft-Delete Convention and the `RemoveDispensaryResponse` precedent fix this shape; the echo
of the retired brand lets the client observe the final state without a follow-up `GET`. A dedicated
`RemoveBrandResponse` (rather than reusing `GetBrandResponse`) enforces the seven-field contract structurally —
the compiler guarantees no audit/lifecycle/social field can leak.

**Alternatives considered:**
- *`204 No Content`* — deferred per the convention (the project standard keeps the body for logical deletes).
- *Reuse `GetBrandResponse`* — rejected: it exposes 13 fields including social URLs and `enabled`, violating the
  spec's exposure rule.

### D-3 — Path variable stays `{id}` (`Long`)

**Decision:** `@DeleteMapping("/{id}")` with `@PathVariable Long id`, matching the existing
`GET /{id}` and `PATCH /{id}` operations on `BrandApi`.

**Rationale:** The ticket wrote `{brandId}`, but `BrandApi` already binds the same resource identifier as
`{id}` in `Long` on every operation. Keeping one name and one type per resource avoids forking the API surface
and keeps the existing type-mismatch handler (`400`, field `id`) applicable verbatim.

**Alternatives considered:**
- *`{brandId}`* — rejected: inconsistent with the existing operations on the same resource; would suggest a
  different binding path than the one the `400` contract relies on.

### D-4 — "Used in a product" = at least one **non-deleted** product

**Decision:** The guard counts a brand as used only when at least one *live* product references it. Soft-deleted
(withdrawn) products never block retirement.

**Rationale:** `Product` carries `@SQLRestriction("deleted_at IS NULL")`, so every JPA query over `Product` —
including the derived guard query — automatically excludes soft-deleted rows. This makes the spec scenario
("only soft-deleted products do not block retirement") fall out of the existing mapping with zero duplicated
predicates, and it matches the business intent: a withdrawn product no longer keeps a manufacturer selectable
in the live catalog.

**Alternatives considered:**
- *Any referencing product row, live or deleted* — rejected: retirement would be permanently blocked by
  history, defeating the feature's purpose and contradicting the spec.
- *Native `SELECT EXISTS(... WHERE brand_id = ? AND deleted_at IS NULL)`* — rejected under D-5: duplicates the
  soft-delete predicate that `@SQLRestriction` already owns.

### D-5 — Guard lives on `ProductRepository` as derived `existsByBrandId` (fallback `findFirstByBrandId` + `isPresent`); count queries forbidden

**Decision:** `boolean existsByBrandId(Long brandId)` — a Spring Data derived query on `ProductRepository`,
relying on `Product`'s `@SQLRestriction`. If the query parser cannot split `BrandId`, the fallback is derived
`Optional<Product> findFirstByBrandId(Long)` + `isPresent()`. A count query is forbidden on every path (code,
fallback, tests, docs).

**Rationale:** This mirrors the in-repository precedent `existsByOcpc(String)`, which the codebase already
documents as "relying on `Product`'s `@SQLRestriction` … without repeating the predicate". It is a read-only,
cross-aggregate boolean with no cycle: `BrandServiceImpl` asks the product aggregate one question and never
touches `Product` state. An `exists*`/`findFirst*` shape stops at the first matching row (the DB planner
short-circuits), which is exactly the first-match existence semantics NFR-4c requires. DDD-wise this is a
deliberate, minimal cross-aggregate read — the alternative (a domain-service guard) would add a layer to answer
one boolean.

**Alternatives considered:**
- *`select count(p) > 0 …`* — forbidden: counts every matching row; violates NFR-4c and the statement budget's
  spirit even when the count is cheap.
- *Native `SELECT EXISTS(...)`* — rejected: duplicates `Product`'s soft-delete predicate that `@SQLRestriction`
  already owns; the anti-corruption seam the backend standards mention is unnecessary here because `Product`
  is a first-class entity in the same module.
- *Guard inside the `brands` UPDATE (e.g. conditional write)* — rejected: couples the guard to the write and
  conflicts with D-6's `save` path and D-11's no-arbitration contract.

### D-6 — Soft delete by setting `deletedAt` + `save`, never `repository.delete`; `@PreUpdate` refreshes `modified_at` (audit, not a marker)

**Decision:** Retirement sets `brand.setDeletedAt(LocalDateTime.now())` and saves through `BrandRepository`.
`deleted_at` is the **only retirement marker**; `modified_at` is additionally refreshed by the existing
`BaseEntity.@PreUpdate` callback on the same `UPDATE` statement — audit behaviour, not a second marker. No
`DELETE` statement ever targets `brands` (NFR-2).

**Rationale:** This mirrors `DispensaryServiceImpl.deleteById`. Setting the flag in the JVM and flushing through
the entity lifecycle gives (a) the same JVM clock for `deleted_at`, (b) a managed entity after commit — which
the controller needs for the post-commit lazy mapping of `brandTypeName` (D-9), and (c) `modified_at` refreshed
by `@PreUpdate` on the same statement, so the write is `UPDATE brands SET deleted_at = ?, modified_at = ? WHERE
id = ?` — one statement, correct audit trail. `repository.delete(brand)` is rejected even though `Brand`'s
`@SQLDelete` would keep it logical: `@SQLDelete` uses the **DB clock** (`now()`) and bypasses `@PreUpdate`,
leaving a stale `modified_at` — a silently wrong audit trail. "Only `deleted_at`" therefore means *the only
retirement marker*, not the only column written; the specs state this explicitly.

**Alternatives considered:**
- *`repository.delete(brand)` via the existing `@SQLDelete`* — rejected: DB clock, stale `modified_at`, and the
  entity is no longer managed for the response mapping.
- *`@Modifying` conditional UPDATE (`... WHERE deleted_at IS NULL`)* — rejected: that is affected-row
  arbitration, which D-11 excludes; it would also fork the retirement path from the audit lifecycle.

### D-7 — `deleteById` returns `Brand` and throws (like `update`), not an `Optional`

**Decision:** `Brand deleteById(Long id) throws NotFoundException, ConflictException` on `BrandService`;
`BrandServiceImpl` implements it. The Javadoc carries an `@implNote` stating that overlapping duplicates are
not arbitrated (D-11).

**Rationale:** The controller needs the retired entity to map `RemoveBrandResponse`; a throwing signature keeps
error mapping where it already lives — the service throws, `GlobalExceptionHandler` maps `404`/`409`. This
follows the `update(...)` style rather than the `DispensaryService.deleteById` `Optional<...>` style, so the
controller stays a pure mapper with no `orElseThrow` logic of its own.

**Alternatives considered:**
- *`Optional<Brand> deleteById(...)` (Dispensary precedent)* — rejected: pushes the not-found decision into the
  controller, splitting the error contract across layers and duplicating the `NotFoundException` mapping the
  handler already provides.

### D-8 — The check/retire window is an ACCEPTED, documented exception (products-management invariant amended); no lock, isolation override or retry

**Decision:** The guard is not serialized against concurrent product creation. A `POST /api/products` that
resolved the brand as live and commits after a concurrent retirement may persist a live product referencing the
just-retired brand. The system does not detect, repair, report, back-fill or retry it. The
`products-management` delta amends the resolvability invariant to an explicit **creation-time** condition so the
accepted exception does not contradict an existing invariant.

**Rationale:** Closing the window requires a locking read held by *product creation* or `SERIALIZABLE` isolation
with retry — neither exists, and neither belongs in a delete-endpoint story. Critically, **a delete-side lock
does not close it**: PostgreSQL takes an implicit `FOR KEY SHARE` lock on the parent `brands` row for the child
`INSERT`, which is compatible with the soft-delete's `FOR NO KEY UPDATE` — so even `SELECT ... FOR UPDATE` in
the delete path would not prevent the interleaving. Acceptance is safe: the `brands` row is soft-deleted, never
removed, so the child's foreign key stays satisfied, no data is lost, and the window is exactly one creation
transaction. The window can be closed later (locking read in creation, or `SERIALIZABLE` + retry) without
changing this endpoint's contract.

**Alternatives considered:**
- *Pessimistic lock in the delete path* — rejected: does not close the window (lock-mode compatibility above)
  and adds latency for nothing (also excluded by NFR-11).
- *`SERIALIZABLE` + retry* — rejected: retry semantics are a non-goal; adds failure modes to a plain delete.
- *Detect-and-repair background job* — rejected: scope creep; the spec forbids detecting or repairing.

### D-9 — Statement budget: 3 transactional + 1 mapping = 4; eager fetching rejected; OSIV-dependent mapping path

**Decision:** A successful request executes exactly four statements:

| # | Statement | Phase |
|---|---|---|
| 1 | `SELECT` brand by id | transactional (resolve) |
| 2 | `SELECT` guard (`existsByBrandId`, first-match) | transactional (guard) |
| 3 | `UPDATE brands SET deleted_at = ?, modified_at = ? WHERE id = ?` | transactional (retire; `@PreUpdate` writes `modified_at` on the same statement) |
| 4 | `SELECT` on `brand_types` | mapping — `brand.getBrandType().getName()` initialises the lazy proxy **after** `deleteById` commits, under `open-in-view: true` |

**Rationale:** The budget is end-to-end, not just the transaction. Eager fetching (`@EntityGraph`/`JOIN FETCH`)
is rejected: `docs/backend-standards.md` documents this delete-and-map path as OSIV-dependent, the existing
`GET`/`PATCH` operations map the same lazy association the same way (one extra `SELECT`, no N+1 on a single
row), and an eager variant would add a repository method and its tests to a story whose only repository change
is the guard. The mapping stays in the controller (pure mapper) and the service stays persistence
orchestration. The Step N+1 verification report records the measured count of 4.

**Alternatives considered:**
- *`@EntityGraph`/`JOIN FETCH` on the resolve query* — rejected (above); it remains the **approved migration
  path** if OSIV is ever disabled (see Risk 11 and NFR-10).
- *Move the mapping into the service transaction* — rejected: couples response shaping to persistence
  orchestration and changes the controller's pure-mapper role; also unnecessary while OSIV is on.

### D-10 — NO index on `products.brand_id`; migration out of scope; deferral threshold and future DDL recorded as a trigger

**Decision:** No Flyway migration is added and no index is created on `products.brand_id`. The guard runs as a
sequential scan with an accepted performance threshold: **≤ 50 ms p95 at ≤ 50,000 product rows**. The future
remediation is recorded so the deferral is a decision, not an omission:

```sql
-- Trigger: guard p95 exceeds the threshold, or product volume is expected to pass ~50,000 rows
CREATE INDEX "ix_products_brand_live" ON "products" ("brand_id") WHERE "deleted_at" IS NULL;
```

**Rationale:** `V0.1.0` contains no `CREATE INDEX` on `products.brand_id`, PostgreSQL does not automatically
index FK referencing columns, and `ddl-auto: none` means the ORM will never create one. An earlier draft of the
NFR asserted an index that does not exist; this design corrects that premise. A partial index (`WHERE
deleted_at IS NULL`) is the right future shape because the guard only ever probes live products. Adding the
migration now would turn a code-only story into a DDL change for a scan that is well within threshold at
current volumes.

**Alternatives considered:**
- *Add the index migration in this change* — rejected: out of scope per the proposal; DDL review/deployment for
  a scan that meets threshold is not justified.
- *Rely on the FK implying an index* — rejected as factually wrong: PostgreSQL does not create one implicitly.

### D-11 — Duplicate DELETEs: `404` guarantee only for a retry starting AFTER the first retirement committed; overlapping duplicates MAY both return `200`; NOT concurrency-idempotent; no `@Version`, no affected-row check, no lock, no retry

**Decision:** Only a retry whose resolution begins **after** a previous retirement committed is guaranteed
`404` (it resolves the brand through `@SQLRestriction`, sees `deleted_at` set, and reports not-found). Two
overlapping `DELETE`s that each resolve the brand before either retirement commits are **not arbitrated** —
both may return `200 OK`. No optimistic locking, no affected-row check, no lock, no retry is introduced, and no
automated test forces the overlap.

**Rationale:** Producing exactly one `200` and one `404` would require one of three mechanisms, all excluded:
(a) `@Version` optimistic locking — no version column exists on any entity, adding one touches every entity and
surfaces an unmapped optimistic-lock failure (`OptimisticLockException` → `500`) on a plain `DELETE`, breaking
the `{200, 400, 404, 409}` surface; (b) an affected-row check via a conditional `UPDATE ... WHERE deleted_at IS
NULL` — unreachable through the `save` path that D-6 fixes; (c) a locking read — forbidden by NFR-11. The
overlap is also **harmless**: both requests write the same column on the same row, the final state is identical
(one soft-deleted row, FK intact), and a `200` echoing the retired brand is truthful at the moment it is
returned. The case the ticket actually describes — a re-send after completion — keeps the strict `404`.
Arbitration remains an additive future path (`@Version` + an optimistic-lock handler) that does not change this
endpoint's contract for non-overlapping callers.

**Alternatives considered:**
- *`@Version` on `Brand`/`BaseEntity`* — rejected (rationale above; also NFR-12).
- *Conditional `UPDATE` + affected-row arbitration, loser gets `409`/`412`/`404`* — rejected: unreachable via
  `save` (D-6), and inventing a loser status contradicts the spec's status surface.
- *`SELECT ... FOR UPDATE` on the resolve step* — rejected: forbidden by NFR-11, and it would not address the
  D-8 window either.

### Decision artifact — `BrandServiceImpl.deleteById` (illustrative, not the deliverable)

The enriched story's sketch, included to make D-1/D-5/D-6/D-7/D-11 concrete. Note one grounding detail: because
`Brand` carries `@SQLRestriction`, `findById` already excludes retired rows, so the in-memory
`deletedAt == null` filter is defense-in-depth mirroring the `DispensaryServiceImpl` pattern, not the primary
mechanism.

```java
@Override
@Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
public Brand deleteById(Long id) throws NotFoundException, ConflictException {
  // 1. Resolve first: 404 always wins over 409 (spec ordering).
  Brand brand =
      this.brandRepository
          .findById(id)
          .filter(candidate -> candidate.getDeletedAt() == null)
          .orElseThrow(
              () -> {
                log.warn("Brand not found with ID: {}", id);
                return new NotFoundException("Brand not found with ID: " + id);
              });

  // 2. Referential guard: a brand still used by live products cannot be retired.
  if (this.productRepository.existsByBrandId(id)) {
    log.warn("Rejected brand deletion: brand {} is used by products", id);
    throw new ConflictException(
        "Brand " + id + " cannot be deleted because it is used by products");
  }

  // 3. Soft delete: mark, never remove. @PreUpdate also refreshes modified_at.
  //    No @Version check and no conditional UPDATE: overlapping duplicate DELETEs
  //    may both succeed (D-11). A retry that starts after this commit sees
  //    deletedAt set at step 1 and returns 404.
  brand.setDeletedAt(LocalDateTime.now());
  return this.brandRepository.save(brand);
}
```

`BrandController.delete(Long id)` calls the service and maps to `RemoveBrandResponse` — the same seven fields,
a pure mapper, no `Optional`/`orElseThrow`. `BrandApi` declares `@DeleteMapping("/{id}")`,
`@ResponseStatus(HttpStatus.OK)`, `@Operation("Delete a brand")` and `@ApiResponses` for `200`, `400`
("Brand identifier cannot be bound to Long — non-numeric or out of range"), `404` (not found or already
deleted) and `409` (referenced by non-deleted products).

### Request flow

```mermaid
sequenceDiagram
    participant C as Client
    participant API as BrandController (BrandApi)
    participant S as BrandServiceImpl (@Transactional)
    participant BR as BrandRepository
    participant PR as ProductRepository
    participant DB as PostgreSQL

    C->>API: DELETE /api/brands/{id}
    alt {id} cannot bind to Long (non-numeric or 64-bit overflow)
        API-->>C: 400 — field "id" (existing type-mismatch handler, no lookup)
    else bound
        API->>S: deleteById(id)
        S->>BR: findById(id)
        BR->>DB: SELECT brands (SQLRestriction excludes retired)
        alt missing or already retired
            S-->>API: NotFoundException
            API-->>C: 404 — field "general"
        else live brand
            S->>PR: existsByBrandId(id)
            PR->>DB: SELECT products (first match, live rows only)
            alt at least one live product references the brand
                S-->>API: ConflictException
                API-->>C: 409 — field "general", brand unmodified
            else unreferenced
                S->>BR: save(brand with deletedAt = now())
                BR->>DB: UPDATE brands SET deleted_at = ?, modified_at = ? WHERE id = ?
                S-->>API: Brand (retired, managed)
                Note over S,DB: transaction commits here
                API->>DB: SELECT brand_types (lazy brandTypeName, OSIV)
                API-->>C: 200 OK — DataResponse<RemoveBrandResponse>
            end
        end
    end
```

### Non-Functional Requirements (recorded contract)

| NFR | Contract |
|---|---|
| NFR-1 | Single `@Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)` unit of work; the `200` is returned only after the soft delete commits. |
| NFR-2 | No `DELETE` statement ever targets `brands` (`fk_products_brands` would make a physical delete an FK violation anyway). |
| NFR-4 / 4b | Exactly 3 transactional statements (brand `SELECT`, guard `SELECT`, one `UPDATE brands SET deleted_at = ?, modified_at = ?`) + exactly 1 mapping statement (`brand_types` `SELECT` after commit under `open-in-view`) = **4 per request end to end**; no N+1, no extra read on `save`. Recorded in the Step N+1 report. |
| NFR-4c | The guard is a first-match existence check — derived `existsByBrandId` or derived `findFirstByBrandId` (LIMIT 1) + `isPresent()`; **never** a count (`count(p) > 0` is forbidden on every path), never a product collection. |
| NFR-5 | No index on `products.brand_id` (D-10): sequential scan; threshold ≤ 50 ms p95 at ≤ 50,000 rows; partial-index DDL recorded above as the trigger; migration out of scope. |
| NFR-10 | `brandTypeName` is read after commit, so the mapping path depends on `open-in-view: true` (documented in `docs/backend-standards.md`) — hence the fourth statement; with OSIV off, fetch inside the transaction (3 statements) via the D-9 approved migration path. |
| NFR-11 | No lock, no non-default isolation, no retry; the check/retire interleaving (D-8) is accepted, recorded in both deltas and here, and never described as a defect. |
| NFR-12 | No `@Version`, no affected-row check, no exactly-one-winner arbitration; two overlapping `DELETE`s MAY both return `200`; only a retry starting after the first retirement committed is guaranteed `404` (D-11). Never described as a defect. |

## Risks / Trade-offs

Both concurrency behaviours below are **accepted, documented exceptions — not defects**. They are recorded as
risks so future readers find them next to their rationale, not because they await a fix in this change.

1. **[Two overlapping DELETEs may both return 200]** → Accepted (D-11 / NFR-12): the sequential retry is
   guaranteed `404`; arbitrating the overlap needs `@Version`, an affected-row check or a lock, all excluded.
   Both calls leave the same final row state (one soft-deleted row, FK intact) and neither client is
   misinformed. Additive to close later via `@Version` + an optimistic-lock handler.
2. **[Concurrent `POST /api/products` between guard and soft delete (TOCTOU) may persist a product referencing
   the just-retired brand]** → Accepted (D-8) and recorded in the `products-management` delta as an amended
   invariant, not a violated one. Integrity holds (the row is soft-deleted, never removed, so the FK stays
   satisfied); the window is one creation transaction; closing it needs a locking read in *product creation* or
   `SERIALIZABLE` + retry — a delete-side lock provably does not close it (`FOR KEY SHARE` vs
   `FOR NO KEY UPDATE`).
3. **[No index on `products.brand_id` — the guard is a sequential scan]** → Accepted (D-10): threshold ≤ 50 ms
   p95 at ≤ 50,000 rows; partial-index DDL and trigger recorded in NFR-5; the migration is out of scope.
4. **[Test fixtures violate `fk_products_brands` during teardown]** → The FK has no `ON DELETE CASCADE`, so once
   endpoint tests seed a product, a brands-first teardown violates the FK. Mitigation: teardown order is
   mandatory — delete products (and dependent rows) **before** brands, mirroring `ProductEndpointsTests`
   (products → strains → seed_companies → strain_types → brands → subcategories → categories → collections →
   units; `brandTypeRepository.deleteAll()` last).
5. **[Guard latency grows with the `products` table]** → The sequential scan is linear in table size. Mitigation:
   the NFR-5 threshold is an explicit, measurable budget recorded in the Step N+1 report; the partial index DDL
   is the pre-agreed remediation once the trigger fires.
6. **[Missing and already-retired are indistinguishable (`404` in both cases)]** → Deliberate per the spec (no
   existence oracle for retired resources). Mitigation: documented in the API `@ApiResponses` text
   ("not found or already deleted") so clients do not treat a repeat `404` as data loss.
7. **[No authentication/authorization on the endpoint]** → Accepted scope: no auth model exists in the system;
   the endpoint is exactly as protected as every other brands operation. Mitigation: recorded as out of scope;
   any future auth layer applies uniformly.
8. **[`deleted_by` stays null]** → Same root cause: no auth model means no authenticated principal to record.
   Mitigation: accepted and documented; the audit trail is `deleted_at` + `modified_at` via `@PreUpdate`.
9. **[Regression to `repository.delete(...)` or a count-based guard]** → The wrong patterns are one keystroke
   away (`delete`, `countBy...`). Mitigation: unit tests assert `save` is called and `delete` never is (U-cases),
   and NFR-4c forbids count queries on every path including tests; the Javadoc `@implNote` carries the D-11
   rationale at the code site.
10. **[`modified_at` written on retirement could be misread as a second retirement marker]** → Mitigation: the
    specs and D-6 state explicitly that `deleted_at` is the *only retirement marker* and `modified_at` is
    `@PreUpdate` audit behaviour; `docs/data-model.md` is updated to say the same.
11. **[The `brandTypeName` mapping is load-bearing on `open-in-view: true`]** → `BrandController.delete` reads
    `brand.getBrandType().getName()` *after* `deleteById`'s transaction commits, through a Hibernate lazy proxy.
    Reproduction if OSIV is disabled: the session is closed at commit, the proxy init throws
    `LazyInitializationException`, and the existing catch-all maps it to `500` on a request that already
    committed its write — the client sees a `500` for a retirement that actually happened. Mitigation: OSIV is
    on (`application.yml`) and `docs/backend-standards.md` documents the coupling; the **approved migration
    path** if OSIV is ever disabled is D-9's fetch-inside-the-transaction variant (`@EntityGraph`/`JOIN FETCH`
    on the resolve query, or an in-transaction DTO projection), which keeps the endpoint at 3 statements and
    changes no API contract. Do **not** "optimise" the current path with eager fetching now — it would add a
    repository method and tests to a story whose only repository change is the guard.

## Migration Plan

- **Database:** none. `brands.deleted_at` and `brands.modified_at` already exist (Flyway `V0.1.0`);
  `ddl-auto: none`; no index is added (D-10). No Flyway script ships with this change.
- **Deploy:** standard code deploy. `RemoveBrandResponse`, the `ProductRepository` guard method, the
  `BrandService.deleteById` signature + `BrandServiceImpl` implementation, and the `BrandApi`/`BrandController`
  operation are discovered by the existing component/repository scans; no configuration changes.
- **Compatibility:** purely additive on the API surface (`DELETE` on an existing resource); existing
  `GET`/`POST`/`PATCH` operations and their tests are untouched. The `products-management` semantic amendment
  (creation-time resolvability) matches what `POST /api/products` already does — a soft-deleted brand was
  already invisible to resolution through `@SQLRestriction`; the delta makes the invariant explicit.
- **Rollback:** revert the code (remove the new operation and DTO); the database is untouched, so rollback is
  clean and no data repair is needed — soft-deleted rows simply become un-retirable again, which is the
  pre-change behaviour.
- **Feature branch:** `feat/KAN-7` (per the change's Definition of Done; created in the tasks/apply phase).

## Open Questions

None — D-1 through D-11 are closed in the enriched user story, including both reviewer-pass findings (D-8,
D-11), and every question that would alter the specs, the approach or the task breakdown has been resolved into
the decisions above.
