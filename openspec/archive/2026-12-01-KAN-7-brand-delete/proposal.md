## Why

Catalog administrators need to retire a brand that is no longer carried, without breaking the products that reference it, without losing history, and without the retired brand reappearing in listings. Brands are soft-deleted in this codebase, but no delete endpoint exists for them today, and the shipped `PATCH` write path can write a stale `deleted_at = NULL` back over a concurrently committed soft-delete — silently resurrecting a brand that was already retired. This change delivers the brand-delete capability and closes that corruption path.

## What Changes

- **New endpoint** `DELETE /api/brands/{brandId}` — soft-deletes a brand and returns `200 OK` with `DataResponse<RemoveBrandResponse>` (new payload: `id`, `name`, `description`, `email`, `stateLicense`, `brandTypeName`, `logoImageUrl`, `adminId`, `enabled`; no audit fields). No request body; `204` is not used, per the project's soft-delete convention.
- **`404 Not Found`** for a brand that does not exist **or** is already soft-deleted (sequential or concurrent). A missing resource is never reported as `409`, even when it would also have failed the guard.
- **`409 Conflict` (not `400`) when a live product references the brand** — the ticket's original "bad request" wording is superseded by the project's Business Conflict rule, which reserves `400` for malformed input. The guard runs before the mutation, so a rejected delete writes nothing.
- **`400 Bad Request`** for a non-numeric `brandId` (existing type-mismatch handler), never for a business-state conflict.
- **Sanitized infrastructure-conflict fallback** — an unexpected `DataIntegrityViolationException` maps to `409` with field `data_integrity` and a fixed sanitized message; the raw exception text is logged, never returned.
- **Guard reference scope** — only *live* (non-deleted) products block the delete. Soft-deleted products, `brand_images`, `brand_videos`, `brand_featured_products` and `fav_user_brands` (a schema-only reference with no enforced foreign key) do not; their rows and foreign keys remain valid because soft-delete never removes the row.
- **A single locking read shared by every brand write path**, so a `PATCH` can never resurrect a soft-deleted brand, and no write path may ever clear `deleted_at` (`NULL → timestamp` only; no un-delete operation exists).
- **Product-side invariant restated as a creation-time invariant** — a product may only be created while every entity it references is resolvable at that instant. Once committed, a product's reference set is frozen history: a later brand soft-delete never deletes, hides, invalidates or mutates the product, and the `409` guard is never re-run retroactively.
- **Concurrency outcomes are deterministic** — two concurrent deletes yield one `200` and one `404` (never `409`, never `500`); a `PATCH` overlapping a committed soft-delete yields `404` and writes nothing; no lock timeout exists, so a wait cannot become `500`.
- **No physical deletion** — the row is never removed; `deleted_at` is set, `modified_at` refreshed, and `deleted_by` stays `NULL` (no authenticated principal exists). No database migration, no product write-path change, no authorization change.

### Documented behaviour changes

Two existing behaviours change. The endpoint itself is purely additive.

1. **The `data_integrity` conflict message is sanitized** to a fixed string. Clients that parsed the raw database message in the `409` body will no longer see it.
2. **`PATCH /api/brands/{brandId}` now takes the same exclusive row lock as the delete path** and returns `404` when it overlaps a committed soft-delete. The sequential contract is unchanged (`200` for a live brand, `404` for a deleted or missing one); this removes an existing data-corruption path.

## Capabilities

### New Capabilities

<!-- None. This change extends the existing `brands-management` and `products-management`
     capabilities rather than introducing a new domain area. -->

### Modified Capabilities

- `brands-management`: adds the delete requirement (the `200` / `404` / `409` / `400` contract, the live-product guard and its reference scope, the concurrency outcomes, and the never-physically-removed state); extends the existing `PATCH` requirement with the shared locking read, the `404`-over-a-committed-soft-delete outcome and the "`deleted_at` is never cleared" invariant; and extends the standard error-response requirement with the business-conflict `409` and the sanitized `data_integrity` `409` fallback.
- `products-management`: restates the product→brand reference rule as a creation-time invariant and adds the accepted stale-reference scenarios (a live product may legitimately point at a soft-deleted brand; product reads and updates must degrade gracefully and MUST NOT fail because the brand is no longer resolvable).

## Impact

- **API / presentation**: new `DELETE /api/brands/{brandId}` on `BrandApi` + `BrandController` (documenting `200` / `400` / `404` / `409`, never `204`); new `RemoveBrandResponse` record; the `PATCH` `404` description extended with the concurrent-delete case; `GlobalExceptionHandler` sanitizes the `data_integrity` handler.
- **Application**: `BrandService` / `BrandServiceImpl` gain the delete operation and the `ProductRepository` dependency; the existing update path switches to the shared locking read and never assigns `deleted_at`.
- **Domain**: `Brand` gains `@DynamicUpdate` (the only entity change); `BrandRepository` gains the pessimistic-locking lookup used by write paths; `ProductRepository` gains the live-product existence check.
- **Error taxonomy**: no new status codes; the `ConflictException` → `409` mapping already exists.
- **Database**: no Flyway migration — `deleted_at` / `deleted_by` already exist; no schema change; no speculative index is added on `products.brand_id`.
- **Tests**: service and controller unit tests, endpoint integration tests (including deterministic external-lock-holder tests for the delete path and for `PATCH`-vs-`DELETE`), repository tests for the new lookups, and a handler test asserting the sanitized `data_integrity` body.
- **Documentation**: `docs/backend-standards.md` (referential guard under an exclusive row lock, the shared-locking-read rule, the sanitized `data_integrity` message) and `docs/data-model.md` (logical deletion, the live-product guard, `deleted_by` unpopulated, no cascade to children, the FK-less `fav_user_brands` reference, and the shared `PATCH`/`DELETE` row lock).
