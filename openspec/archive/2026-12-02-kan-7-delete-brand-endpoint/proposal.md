## Why

Brand retirement has no supported path in the API today: once a brand is listed it stays listed forever, and operators who need to withdraw a manufacturer or supplier resort to manual SQL against the `brands` table. That workaround is unsafe — it bypasses the project's soft-delete convention, can leave the catalog referencing a brand that no longer exists, and gives no audit trail of the retirement. This change gives platform administrators and catalog operators a single documented endpoint, `DELETE /api/brands/{id}`, that retires a brand by soft delete while preserving its history and the referential integrity of the products that referenced it.

## What Changes

- **New `DELETE /api/brands/{id}` endpoint** that retires a brand by soft delete: the `brands` row stays present and `deleted_at` is set. `deleted_at` is the only retirement marker; `modified_at` is additionally refreshed by the existing `@PreUpdate` audit callback (audit behaviour, not a second marker). No `DELETE` statement ever targets `brands`.
- **Success contract**: HTTP `200 OK` with the retired brand in the standard `DataResponse`, exposing only `id`, `name`, `description`, `email`, `stateLicense`, `brandTypeName`, `adminId` — never audit, lifecycle or social fields. The retired brand then disappears from list/get/patch reads through the existing soft-delete restriction.
- **Referential-integrity guard**: a brand still referenced by at least one *non-deleted* product cannot be retired. The system answers `409 Conflict` (error field `general`, message stating the brand is used by products) and leaves the brand unmodified. Soft-deleted products do not block retirement.
- **Status surface is exactly `{200, 400, 404, 409}`**:
  - `400` — the path identifier cannot be bound to a `Long` (non-numeric text *or* a value outside the signed 64-bit range). This is produced by the existing type-mismatch handler before any brand lookup, and is the only `400` on this endpoint.
  - `404` — no brand with that identifier, **or** the brand was already retired. Missing and retired are deliberately indistinguishable.
  - `409` — the brand is referenced by a live product.
  - The ticket's original wording ("a bad request with the error") is superseded by `409`: the project's soft-delete convention reserves `400` for malformed input and mandates `409` for a referential-integrity guard.
- **Ordering guarantee**: binding (`400`) → resolution (`404`) → referential guard (`409`) → retirement (`200`). A missing or already-retired brand is always reported as `404`, never `409`, even when the guard would also fail.
- **Sequential-retry guarantee**: a `DELETE` whose resolution begins *after* a previous retirement committed returns `404`. Overlapping duplicate `DELETE` requests are **not** arbitrated — both may return `200`, the endpoint is explicitly **not** concurrency-idempotent, and no optimistic-locking, locking or affected-row mechanism is introduced. No lock, isolation override or retry is used against concurrent product creation either; that interleaving is an accepted, documented exception rather than a detected or repaired condition.
- **Amended product-creation semantics** in `products-management`: resolvability of `brandId`/`strainId` becomes an explicit *creation-time* condition — a product is created only when every reference resolves at the instant the creation transaction resolves it — and retirement never invalidates an already-created product, because the soft-deleted row stays present and the foreign keys remain satisfied.
- **Testing and documentation**: unit tests (service, controller, repository), integration endpoint tests, and an update to `docs/data-model.md` recording the retirement restriction. No Flyway migration is added.

Explicitly **out of scope**: restore/undelete of a brand, cascading deletion of `brand_images`, `brand_videos` or `brand_featured_products`, bulk delete or delete-by-filter, authentication/authorization, any change to the existing `GET`/`POST`/`PATCH` brand endpoints, and an index on `products.brand_id`.

## Capabilities

### New Capabilities

<!-- None. This change introduces no new capability: brand retirement is an
     extension of the already-established brands-management capability. -->

### Modified Capabilities

- `brands-management` (`openspec/specs/brands-management/spec.md`): adds a new requirement covering brand retirement via `DELETE /api/brands/{id}` — soft-delete semantics with `deleted_at` as the sole retirement marker, the `200 OK` + `DataResponse` success contract, `404` for missing/already-retired brands, `409` for a brand referenced by a live product, `400` limited to identifiers that cannot be bound to a `Long`, the resolution-before-guard ordering, the sequential-retry guarantee, and the explicit acceptance of unarbitrated overlapping duplicates and of the non-serialized retirement-versus-creation window.
- `products-management` (`openspec/specs/products-management/spec.md`): amends the existing *Resolution of the references a product depends on* requirement so that resolvability is an explicit creation-time condition (a soft-deleted `brandId`/`strainId` is treated as non-existent at creation time only), and records the accepted concurrency exception whereby a product created concurrently with a brand retirement may persist referencing the retired brand — the row survives, the system does not detect, repair, report, back-fill or retry it.

## Impact

- **Presentation**: `BrandApi` gains a `DELETE /api/brands/{id}` operation documented with `200`, `400`, `404` and `409` responses; `BrandController` gains the corresponding handler. A new `RemoveBrandResponse` DTO is added with exactly the seven public fields listed above. Existing `GET`/`POST`/`PATCH` brand operations are unchanged.
- **Application**: `BrandService` gains a `deleteById` operation and `BrandServiceImpl` implements it as *resolve → guard → soft delete* inside a single transactional unit of work. The service additionally depends on the product aggregate for the referential guard.
- **Domain**: `ProductRepository` gains a first-match existence check over non-deleted products, relying on the existing soft-delete restriction rather than duplicating the predicate. The `Brand` entity, `BaseEntity`, `BrandRepository`, `GlobalExceptionHandler`, `ConflictException`, `NotFoundException`, `DataResponse` and `ErrorResponse` are unchanged — no `@Version`, no `@EntityGraph`, no physical delete.
- **API surface**: one new endpoint on the existing brands resource; the status surface of that endpoint is `{200, 400, 404, 409}` and no `5xx` is expected.
- **Database**: no migration. The `brands.deleted_at` and `brands.modified_at` columns already exist; no index is added on `products.brand_id` (the deferral threshold and the future partial-index DDL are recorded as a design-level trigger).
- **Documentation**: `docs/data-model.md` — Brands section records the retirement restriction and that retirement is a soft delete. No documentation claims an index on `products.brand_id`.
- **Downstream effects**: product creation must continue to treat a soft-deleted brand as non-existent; existing brand read paths keep filtering soft-deleted brands through the existing restriction.
