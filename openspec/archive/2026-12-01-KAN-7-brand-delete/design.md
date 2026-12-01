# Design — KAN-7 Brand Delete

## Context

Motivation and scope come from `proposal.md` (Why / What Changes); the behavioral
contract comes from the delta specs (`specs/brands-management/spec.md`,
`specs/products-management/spec.md`). This document covers only HOW.

Current state that shapes the approach:

- `Brand` (`domain/models/brand/Brand.java`) is already a soft-deletable entity:
  `@SQLRestriction("deleted_at IS NULL")` filters every read, `@SQLDelete` maps
  `remove()`, and `deleted_at` / `deleted_by` live on `BaseEntity` with
  `@PreUpdate` refreshing `modified_at`. No schema change is needed for a delete.
- `BrandRepository` is an empty `JpaRepository`. `BrandServiceImpl.update`
  resolves the brand with a plain transactional `findById`, mutates and saves —
  no lock, no `@Version`, and `deletedAt` is updatable. A PATCH that read the
  brand before a concurrent DELETE committed could write the stale
  `deleted_at = NULL` back and resurrect a retired brand (the blocking finding,
  decision D8 below).
- `BrandApi` / `BrandController` expose GET / POST / PATCH only; there is no
  DELETE route. The response-mapping precedent (`RemoveDispensaryResponse`
  shape, `200` + `DataResponse`, never `204`) is established by the dispensary
  delete path and `docs/backend-standards.md` ("Soft-Delete Convention").
- `GlobalExceptionHandler` already maps `NotFoundException → 404`,
  `ConflictException → 409` (field `general`), and
  `MethodArgumentTypeMismatchException → 400`. The
  `DataIntegrityViolationException` handler currently echoes `ex.getMessage()`
  into the `409` body — unsanitized, and this change fixes it.
- `ProductRepository.existsByOcpc` shows the derived-query convention for
  live-product existence checks (relying on `Product`'s `@SQLRestriction`
  rather than repeating the predicate).
- `spring.jpa.open-in-view: true` in `src/main/resources/application.yml`
  (line 46). The brand delete-and-map path is load-bearing on it — see risk 11.

## Goals / Non-Goals

**Goals:**

- A deterministic outcome per failure mode: `200` success, `404` missing or
  already soft-deleted (sequential and concurrent), `409` live-product guard,
  `400` malformed id — never `500`, never a second write.
- One exclusive locking read (`BrandRepository.findByIdForUpdate`) shared by
  every brand write path, so no ordering of concurrent PATCH and DELETE can
  leave a soft-deleted brand live again.
- The referential guard evaluated after the resource is resolved and before any
  mutation, so a rejected delete writes nothing.
- Minimal footprint: one new repository method per repository, one new service
  operation, one new endpoint + response record, one entity annotation
  (`@DynamicUpdate`), one handler sanitization. No migration, no pom/yml change.

**Non-Goals:**

- No physical deletion, no restore/undelete, no path that clears `deleted_at`
  (this is precisely what makes the never-resurrect invariant safe).
- No change to the product write path — no lock, no re-validation, no
  compensating action (decision D2).
- No cascade of any kind to child rows (`brand_images`, `brand_videos`,
  `brand_featured_products`, `fav_user_brands`) and no referential guards for
  non-product references (decision D5).
- No authorization change, no `deleted_by` population (no authenticated
  principal exists), no pagination/bulk delete.
- No speculative index on `products.brand_id` and no enforced coverage gate
  (`jacoco:check` + merge) — both recorded below as accepted trade-offs, not
  silently ignored.

## Decisions

### D1 — `409 Conflict` (not `400`) for a brand used by a live product

The ticket's original wording ("a bad request with the error must be returned")
is superseded by `docs/backend-standards.md` ("Business Conflict (`409`)"): a
business rule rejecting an otherwise well-formed request because the current
state of the aggregate does not allow the operation is a `409` on the `general`
field; `400` is reserved for malformed input (the non-numeric `brandId` case,
handled by the existing type-mismatch handler). A `400` would be misleading —
the payload is well-formed, the catalog state prevents the operation. The
`ConflictException → 409` mapping already exists in `GlobalExceptionHandler`, so
the error taxonomy is untouched.

**Alternatives considered:** `400 Bad Request` (ticket's original wording —
rejected: it conflates malformed input with business state and would require
editing the standard first); `422 Unprocessable Entity` (rejected: not in the
project's taxonomy, adds a new status code for one endpoint).

### D2 — The product→brand invariant is a creation-time invariant

A product may only be created while every entity it references is resolvable at
that instant (the products-management delta restates this). Once committed, a
product's reference set is frozen history: a later brand soft-delete never
deletes, hides, invalidates or mutates the product, and the `409` guard is never
re-run retroactively. **No lock and no re-validation is added to the product
write path.**

The accepted stale-reference state (a live product pointing at a soft-deleted
brand) is normative, not a defect. It is reachable only through this
interleaving: the product's brand reference is resolved as live *before* the
DELETE commits, and the product's INSERT flushes *after* the DELETE commits. The
insert cannot land in between, because its foreign-key check on `brands.id`
takes `FOR KEY SHARE`, which conflicts with the delete transaction's `FOR
UPDATE` row lock — the insert blocks until the delete commits and then
succeeds, since soft-delete never removes the row and the FK stays valid. Note
that resolution is not limited to "before the delete acquired its lock": an
ordinary (non-locking) read is not blocked by a row lock, so a product creation
that resolved the brand while the delete was in flight still commits
successfully after waiting at flush. No compensating action is safe (the
product is legitimate history), so the state is accepted and product
reads/updates must degrade gracefully (see the products-management delta
scenarios).

**Alternatives considered:** re-validating product references on every product
update (rejected: turns frozen history into a moving target, breaks legitimate
updates of stale-referencing products); taking a brand lock in the product
write path (rejected: couples two aggregates' write paths to defend a state the
domain accepts); auto-hiding or deleting stale-referencing products (rejected:
no safe compensating action exists).

### D3 — Delete mechanics: evaluation order, concurrency, and state written

Evaluation order (each step fails fast, nothing after the guard writes on
rejection):

1. **Path conversion** — a non-numeric `brandId` fails as `400` via the
   existing `MethodArgumentTypeMismatchException` handler, before any lookup.
2. **Locking read** — `BrandRepository.findByIdForUpdate(id)` is the first DB
   statement. `@SQLRestriction` makes it live-only
   (`SELECT ... FROM brands WHERE id = ? AND deleted_at IS NULL FOR UPDATE`);
   an empty result is `404`, and `404` always wins over the guard.
3. **Referential guard** — `ProductRepository.existsByBrandId(id)` on live
   products; `true` → `409`, nothing written.
4. **Mutation** — `setDeletedAt(LocalDateTime.now())` and save, inside
   `@Transactional(rollbackFor = Exception.class, propagation = REQUIRED)`.
5. **Response** — `200 OK` with `DataResponse<RemoveBrandResponse>`.

**Concurrent deletes:** T1 takes the row lock, guards, writes `deleted_at`,
commits. T2 blocks on the locking read, then re-evaluates the
`deleted_at IS NULL` predicate against the committed row version (READ
COMMITTED), resolves no row and returns `404` — never `409`, never `500`, no
second write. Exactly one `200` per brand.

**Idempotency:** effect-idempotent. A repeat delete (double submit / retry) is
`404`, because the deleted brand is unobservable — consistent with GET and
PATCH on the same id, and documented in the OpenAPI `404` description.

**Deadlocks:** the delete takes one exclusive row lock (`brands.id`) and then
performs non-locking reads on `products`. A concurrent product INSERT takes
`FOR KEY SHARE` on `brands.id` and simply waits. No code path takes locks in the
inverse order, so no deadlock is reachable.

**State written:** `deleted_at = LocalDateTime.now()` (JVM clock, testable);
`modified_at` refreshed by `BaseEntity`'s `@PreUpdate`; `deleted_by` stays
`NULL` (no authenticated principal exists — inventing one is out of scope); no
boolean `deleted` flag; no Flyway migration (columns already exist); no child
rows touched; the row is never physically removed.

**Alternatives considered:** `204 No Content` (rejected: the project's
soft-delete convention returns `200` + `DataResponse<Remove...Response>`); a
`410 Gone` distinguishing "already deleted" from "never existed" (rejected:
both are `404`, consistent with GET/PATCH and the ticket); driving the delete
through `repository.delete()` / `@SQLDelete` (rejected in favor of an explicit
`setDeletedAt` + `save`: a normal entity update keeps the state transition
visible, testable and inside the same transaction/lock scope as the guard).

### D5 — Reference scope of the guard, per table

| Reference | Blocks delete? | Rationale |
|---|---|---|
| `products.brand_id` (live) | **Yes → `409`** | A live product must never point at an unobservable brand. |
| `products.brand_id` (soft-deleted) | No | History; must not block retirement (UC-6). |
| `brand_images.brand_id` | No (decision) | `BrandImage` is a first-class entity with its own `PENDING`/`UPLOADED`/`DELETED` lifecycle; the FK stays valid because the row survives, and asset lifecycle must not be cascaded by a brand retirement. |
| `brand_videos.brand_id`, `brand_featured_products.brand_id` | No | Enforced FKs (`fk_brand_videos_brands`, `fk_brand_featured_products_brands`) stay valid because the brand row is never removed; no code path exists yet. |
| `fav_user_brands.brand_id` | No | **Corrected rationale:** `fav_user_brands` has NO enforced foreign key — the DDL declares only `brand_id int NOT NULL` with no matching constraint in the FK block. A schema-only reference; the row is untouched. |

The `existsByBrandId` derived query relies on `Product`'s
`@SQLRestriction("deleted_at IS NULL")` for the live-only predicate, mirroring
the existing `existsByOcpc` — the predicate is stated once, on the entity (DRY).
Note: `docs/data-model.md`'s ERD currently labels `fav_user_brands.brand_id` as
an FK; the documentation task corrects that label to match the DDL.

**Alternatives considered:** guarding every referencing table (rejected: child
rows remain valid by construction — soft-delete never removes the parent row —
so extra guards would block retirement for no integrity benefit); guarding only
`products` including soft-deleted ones (rejected: soft-deleted products are
history and must not block retirement).

### D8 (BLOCKING) — A PATCH can never resurrect a soft-deleted brand

**Layer A (normative and sufficient on its own):** `BrandRepository` gains

```java
@Lock(PESSIMISTIC_WRITE)
@Query("SELECT b FROM Brand b WHERE b.id = :id")
Optional<Brand> findByIdForUpdate(Long id);
```

and `BrandServiceImpl.update` resolves the brand with `findByIdForUpdate(id)`
instead of `findById(id)`. `findByIdForUpdate` becomes **the only brand lookup
used by any write path** (update and delete); `findById` stays read-path-only.
No `findByIdAndDeletedAtIsNull` variant is added — it would duplicate the
`@SQLRestriction` predicate.

*Why this is sufficient:* resurrection requires (i) the PATCH reads the brand as
live, (ii) the DELETE commits, (iii) the PATCH flushes its UPDATE. With the
locking read, (i) and (iii) both happen while the PATCH holds the exclusive row
lock, so (ii) cannot occur between them. If the DELETE wins the lock instead,
the queued PATCH's locking read re-evaluates `deleted_at IS NULL` against the
committed row version and resolves no row → `404` before any mutation. A
`if (brand.getDeletedAt() != null)` check in Java may NOT replace the locking
read — it would be dead code (`@SQLRestriction` already filters the statement);
the re-check is performed by the database, against committed state, while the
lock is held.

**Layer B (column-level backstop, also normative):** `@DynamicUpdate` on
`Brand`. The hard invariant is that no write path may ever set `deletedAt` back
to `NULL` — `deleted_at` transitions `NULL → timestamp` only; no un-delete
operation exists; `update` never assigns `deletedAt` and `setDeletedAt(null)` is
forbidden. `@DynamicUpdate` limits each generated UPDATE to changed columns,
so an unchanged `deleted_at` disappears from every PATCH statement; the delete
path still writes the column because it does change it. This is the only entity
mapping change — no `@Version`, no `@SQLDelete` change, no schema change.

**Fallback if `@DynamicUpdate` is rejected during implementation:** a
conditional write (`UPDATE brands SET ... WHERE id = ? AND deleted_at IS NULL`;
zero rows updated → `404`). Having neither form is not acceptable.

**Rejected alternative D9 — optimistic `@Version`:** no entity in this
codebase carries a version column; adding one introduces a new failure mode
(`ObjectOptimisticLockingFailureException` → `409`/`500` mapping) and a
migration, to solve a problem the delete path's row lock already solves with
less machinery.

**Consequences:** PATCH and DELETE (and two DELETEs) serialize on the
`brands.id` row; two concurrent PATCHes serialize too (both `200`, no lost
update); no lock timeout is configured, so a wait can never become a `500`;
sequential behaviour is unchanged (`200` for a live brand, `404` for a deleted
or missing one — the shipped `patchSoftDeleted_shouldReturn404` contract holds);
no new status code; no isolation change. The PATCH OpenAPI `404` description is
extended to mention the concurrent-delete case.

### Non-functional requirements

- **Security:** no request body on DELETE; typed `Long` path variable (malformed
  → `400`, never `500`); parameterised queries only; error messages echo only
  the numeric id or a fixed string — never entity internals, SQL, constraint
  names or stack traces. The `data_integrity` `409` fallback uses the fixed
  message `"The operation conflicts with existing data"`; the raw exception is
  logged server-side at ERROR. Authorization unchanged.
- **Performance:** one locking SELECT by PK + one EXISTS on
  `products(brand_id)` + one UPDATE by PK; no N+1. **Recorded:** the guard's
  EXISTS scans `products.brand_id` without an index today — acceptable at
  current volume; no speculative migration is added; revisit with
  `EXPLAIN (ANALYZE)` evidence if volume grows.
- **Consistency:** single transaction; guard before mutation; lock held for the
  transaction's duration; soft-delete keeps every FK valid, so a
  data-integrity violation is not expected — and is sanitized if it occurs.
- **Concurrency:** one `200` per brand for concurrent deletes (`404` for the
  loser); PATCH overlapping a committed delete → `404`, no resurrection; no
  deadlock; no lock timeout.
- **Observability:** `log.info` on successful delete, `log.warn` when the guard
  rejects, `log.error` (with the exception) on a mapped data-integrity
  violation; never log entity payloads or PII.
- **Maintainability:** the "live only" rule lives only in the entity annotations;
  a single write-path lookup prevents a future write path from reintroducing the
  resurrection bug; `@DynamicUpdate` costs per-statement SQL planning on rare
  admin writes (accepted).
- **Backwards compatibility:** the endpoint is additive. Two documented
  behaviour changes (see `proposal.md` — Documented behaviour changes): the
  sanitized `data_integrity` message, and PATCH now taking the same row lock and
  returning `404` when it overlaps a committed soft-delete. The sequential
  PATCH contract is unchanged; the change removes an existing data-corruption
  path.

### Coverage reality (test command and verification)

`mvn verify` runs Surefire (unit) + Failsafe (integration); `mvn test` alone
does not run the endpoint/repository tests because Surefire excludes
`com/example/demo/integration/**/*`. The POM declares **two separate JaCoCo
agents** (`jacoco-initialize` = `prepare-agent`,
`jacoco-initialize-integration` = `prepare-agent-integration`) and **two
separate reports** (`report`, `report-integration`). There is **no
`jacoco:merge` and no `jacoco:check` execution**, so `mvn verify` neither
produces merged unit+integration coverage nor enforces the 90% threshold, and
cannot fail on coverage. Coverage is a team standard verified manually:
generate the reports (`mvn site`), read the two HTML reports separately, and
record the measured numbers and their source in the change's
`reports/`/progress notes. Caveat: the Failsafe plugin declares its own literal
`argLine` instead of extending `${argLine}`, so confirm `target/jacoco-it.exec`
is non-empty before relying on the integration report — record the finding
rather than reporting coverage that does not exist.

### Concurrency illustration — PATCH vs DELETE

```mermaid
sequenceDiagram
    %% KAN-7 D8: no ordering of concurrent PATCH and DELETE leaves the brand live again.
    participant P as Client (PATCH)
    participant D as Client (DELETE)
    participant S as BrandServiceImpl
    participant DB as PostgreSQL

    rect rgb(235, 245, 255)
    %% Case 1: DELETE wins the row lock
    D->>S: DELETE /api/brands/{id}
    S->>DB: SELECT ... WHERE id=? AND deleted_at IS NULL FOR UPDATE
    DB-->>S: live brand row (row lock held)
    S->>DB: EXISTS (live products referencing brand)
    DB-->>S: false
    S->>DB: UPDATE brands SET deleted_at = now()
    S-->>D: 200 OK (soft-delete commits, lock released)
    P->>S: PATCH /api/brands/{id}
    S->>DB: SELECT ... WHERE id=? AND deleted_at IS NULL FOR UPDATE
    DB-->>S: no row (committed deleted_at fails the predicate)
    S-->>P: 404 Not Found (nothing written)
    end

    rect rgb(255, 250, 235)
    %% Case 2: PATCH wins the row lock
    P->>S: PATCH /api/brands/{id}
    S->>DB: SELECT ... WHERE id=? AND deleted_at IS NULL FOR UPDATE
    DB-->>S: live brand row (row lock held)
    D->>S: DELETE /api/brands/{id}
    S->>DB: SELECT ... WHERE id=? AND deleted_at IS NULL FOR UPDATE
    Note over S,DB: DELETE blocks on the row lock; no lock timeout exists,<br/>so the wait cannot become a 500.
    S->>DB: UPDATE brands SET name = ... (@DynamicUpdate: only changed columns)
    S-->>P: 200 OK (update commits, lock released)
    DB-->>S: DELETE's locking read re-evaluates the predicate
    S->>DB: EXISTS (live products referencing brand)
    alt live product exists
        S-->>D: 409 Conflict (nothing written)
    else no live product
        S->>DB: UPDATE brands SET deleted_at = now()
        S-->>D: 200 OK
    end
    end
```

In both orderings the brand ends either live-with-normal-update or
soft-deleted; no interleaving writes `deleted_at = NULL` over a committed
soft-delete.

## Risks / Trade-offs

1. [A concurrent PATCH could resurrect a soft-deleted brand via a stale
   `deleted_at = NULL` write] → Both write paths resolve through
   `findByIdForUpdate` (`PESSIMISTIC_WRITE`), so read-live and flush both occur
   under the exclusive row lock; `@DynamicUpdate` additionally removes the
   unchanged `deleted_at` column from every PATCH UPDATE statement (D8 layers A
   and B). Proven by deterministic external-lock-holder tests, not just the
   CyclicBarrier smoke test.
2. [Two concurrent deletes could double-write or surface a `500`] → The locking
   read serializes them; the loser re-evaluates `deleted_at IS NULL` against the
   committed row and returns `404`; no lock timeout is configured, so a wait
   can never become a `500`.
3. [`products.brand_id` has no index, so the guard's EXISTS degrades as the
   products table grows] → Accepted at current volume; recorded here rather
   than fixed speculatively; revisit with `EXPLAIN (ANALYZE)` evidence before
   adding any migration.
4. [A live product may legitimately reference a soft-deleted brand (accepted
   stale-reference state), which downstream code might misread as a defect] →
   Normative per D2 and codified in the products-management delta; product
   reads and updates must degrade gracefully and the guard is never re-run
   retroactively.
5. [The exclusive row lock is held for the whole transaction, so contended admin
   writes queue] → Rare back-office operations on a PK-targeted lock; two
   concurrent PATCHes serialize with both returning `200` (no lost update);
   acceptable latency trade-off for correctness.
6. [Sanitizing the `data_integrity` message hides diagnostic detail from
   clients] → The raw exception is logged server-side at ERROR; the client gets
   a fixed message and the `data_integrity` field, which is enough to route the
   failure.
7. [Two documented behaviour changes (sanitized `data_integrity` body; PATCH
   locking and returning `404` on overlap with a committed delete) could
   surprise clients] → Documented in `proposal.md` and in the extended PATCH
   OpenAPI `404` description; the sequential PATCH contract is unchanged
   (`200` live, `404` deleted/missing), so well-behaved clients see no
   difference.
8. [`mvn verify` neither merges JaCoCo reports nor enforces the 90% threshold,
   so coverage regressions cannot fail the build] → Recorded honestly in
   "Coverage reality" above; coverage is verified manually from the two
   separate reports and the numbers are recorded in the change's reports; an
   enforced gate (`jacoco:merge` + `jacoco:check`) is a separate
   build-infrastructure change, explicitly out of scope.
9. [The CyclicBarrier two-thread test synchronizes request starts, not lock
   acquisition, so it cannot by itself prove the interleaving] → It is kept but
   honestly labelled a concurrent-request smoke test; the deterministic
   external-lock-holder tests (an open `SELECT ... FOR UPDATE` transaction
   blocks the endpoint, then commits the soft-delete) provide the actual proof —
   the pre-fix implementation fails them with a `200` and a second write.
10. [`deleted_by` stays `NULL`, leaving the audit trail without an actor] → No
    authenticated principal exists in this codebase; inventing one is out of
    scope. `deleted_at` and the `@PreUpdate`-refreshed `modified_at` still
    record when the retirement happened.
11. [The brand delete-and-map path is load-bearing on
    `spring.jpa.open-in-view: true` — disabling it would turn the delete (and
    the existing read-and-map handlers) into deterministic `500`s] →
    `RemoveBrandResponse.brandTypeName` is derived from `Brand.brandType`, a
    lazy `@ManyToOne` resolved in the controller **after** the service
    transaction has committed (`brand.getBrandType().getName()`, same mapping
    pattern as the existing GET/PATCH responses). With
    `spring.jpa.open-in-view: true` (`src/main/resources/application.yml`, line
    46) the Open Session in View interceptor keeps the persistence context open
    through response rendering, so the lazy proxy initializes fine. If that
    setting is ever disabled, these paths fail with
    `LazyInitializationException` (surfaced as `500` by the generic handler) —
    reproduction: disable OSIV, request `DELETE /api/brands/{id}` for a live
    unreferenced brand, observe `500` after the soft-delete has already
    committed. Mitigation: before any OSIV change, the delete-and-map and
    read-and-map handlers must first fetch or initialize `brandType` inside the
    transaction (`@EntityGraph(attributePaths = {"brandType"})` / `JOIN FETCH`
    on the locking read, or an in-transaction DTO projection). This risk is
    the one referenced by `docs/backend-standards.md` ("Lazy-Association
    Coupling (`open-in-view`)", which points to KAN-7 `design.md` risk 11);
    the coupling is pre-existing and accepted for this change — the new delete
    path simply follows the established mapping convention.

## Migration Plan

- **No database migration.** `deleted_at`, `deleted_by` and `modified_at` already
  exist on `brands`; no schema, Flyway, `pom.xml` or `application.yml` change is
  part of this change.
- **Deploy:** code-only deployment (new repository methods, service operation,
  endpoint, `RemoveBrandResponse`, `@DynamicUpdate` on `Brand`, sanitized
  `data_integrity` handler). The endpoint is additive; the two behaviour
  changes (sanitized message, PATCH locking) take effect at deploy time and are
  documented in the OpenAPI descriptions.
- **Rollback:** revert the deployment. Soft-deletes committed while the change
  was live remain in place — they are valid history rows, and no rollback
  script is needed or provided (an un-delete operation is explicitly out of
  scope). A rolled-back `Brand` mapping loses only `@DynamicUpdate`; the
  locking-read protection is code-level and reverts with it, restoring the
  pre-change PATCH behaviour (the known resurrection window) — acceptable only
  as a last resort, since re-deploying the change re-closes it.
- **Documentation:** `docs/backend-standards.md` (referential guard under an
  exclusive row lock; the shared-locking-read rule for every write path of a
  soft-deletable resource; the sanitized `data_integrity` message) and
  `docs/data-model.md` (logical deletion, the live-product guard, `deleted_by`
  unpopulated, no cascade to children, the FK-less `fav_user_brands` reference,
  and the shared PATCH/DELETE row lock) are updated as part of this change's
  task list, before archiving.
