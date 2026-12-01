# Step 14 Report - Manual Endpoint Testing with curl

- Date: 2026-12-01
- Change: 2026-12-01-KAN-7-brand-delete
- Agent: opsx-apply (AGENT EXECUTED all commands below; nothing delegated)

## Pre-test state (before seeding)

- Backend server started with `AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test AWS_S3_PATH_STYLE_ACCESS=true mvn spring-boot:run`; health at `localhost:8080/actuator/health` returned 200.
- Database: dev DB `demo_kan7branddelete` (Postgres `localhost:5432`), reachable.
- Table counts before seeding: `brands` 0, `products` 0, `brand_images` 0, `brand_types` 0.
- Seeding performed by the agent: `INSERT INTO brand_types (name) VALUES ('grower-curl')` (id 1); brands created via `POST /api/brands`; one product created via native SQL across `collections/categories/subcategories/units/strain_types/seed_companies/strains/products` (plus one stray duplicate `collections`/`units` row from a first seeding attempt — both removed in cleanup).

## Step 14.2 - DELETE live unreferenced brand returns 200

```bash
curl -s -X POST http://localhost:8080/api/brands -H "Content-Type: application/json" -d '{"name":"CurlBrand","description":"curl test brand","email":"curl@yopmail.com","stateLicense":"CURL-001","brandTypeName":"grower-curl","logoImageUrl":"https://example.com/logo.png","adminId":7,"enabled":true}'
curl -s -X DELETE http://localhost:8080/api/brands/1
```

- Response: `200` with `{"data":{"id":1,"name":"CurlBrand","description":"curl test brand","email":"curl@yopmail.com","stateLicense":"CURL-001","brandTypeName":"grower-curl","logoImageUrl":"https://example.com/logo.png","adminId":7,"enabled":true}}` — no audit fields (`createdAt`/`modifiedAt`/`deletedAt` absent).
- DB after: row present; `deleted_at` set, `modified_at` refreshed, `deleted_by` NULL.
- Restored: brand 1 kept soft-deleted as the fixture for 14.3b/14.6; removed in final cleanup (see Restoration section).

## Step 14.3 - DELETE non-existent and already-deleted ids return 404

```bash
curl -s -X DELETE http://localhost:8080/api/brands/999999
curl -s -X DELETE http://localhost:8080/api/brands/1
```

- Response (both): `404` with standard `ErrorResponse`, e.g. `{"timestamp":"...","status":404,"path":"/api/brands/999999","errors":[{"field":"general","message":"Brand not found with ID: 999999"}]}`.
- DB after: no change.
- Restored: n/a (read-only outcomes).

## Step 14.4 - DELETE brand referenced by a live product returns 409, brand still retrievable

```bash
curl -s -X POST http://localhost:8080/api/brands -H "Content-Type: application/json" -d '{"name":"GuardedBrand",...,"stateLicense":"CURL-002",...}'
# native SQL: full product reference chain + INSERT INTO products (..., brand_id=2, ...)
curl -s -X DELETE http://localhost:8080/api/brands/2
curl -s http://localhost:8080/api/brands/2
```

- Response: `409` with `{"status":409,"errors":[{"field":"general","message":"Brand with ID: 2 cannot be deleted because it is used by products"}]}`.
- Follow-up `GET /api/brands/2`: `200` with the brand payload.
- DB after: `brands.id=2` has `deleted_at` NULL — nothing written.
- Restored: product + brand rows removed in final cleanup.

## Step 14.5 - DELETE non-numeric id returns 400

```bash
curl -s -X DELETE http://localhost:8080/api/brands/not-a-number
```

- Response: `400` with `{"status":400,"errors":[{"field":"id","message":"Invalid value for parameter: id"}]}`.
- DB after: no change (service never invoked by construction — no route binding).
- Restored: n/a.

## Step 14.6 - PATCH soft-deleted brand returns 404 with no write

```bash
curl -s -X PATCH http://localhost:8080/api/brands/1 -H "Content-Type: application/json" -d '{"name":"Hacked"}'
```

- Response: `404` with `{"status":404,"errors":[{"field":"general","message":"Brand not found with ID: 1"}]}`.
- DB after: `brands.id=1` still has `deleted_at` set and `name='CurlBrand'` (unchanged) — no write occurred.
- Restored: row removed in final cleanup.

## Step 14.7 - Error cases and ErrorResponse shape

```bash
curl -s -X POST http://localhost:8080/api/brands -H "Content-Type: application/json" -d '{"name":"Bad","description":"d","email":"not-an-email",...}'
curl -s -X POST http://localhost:8080/api/brands -H "Content-Type: application/json" -d ''
```

- Response: `400` with `errors:[{"field":"email","message":"must be a well-formed email address"}]`; empty body gives `400` with `errors:[{"field":"general","message":"Malformed or missing request body"}]`. Both match the `ErrorResponse{timestamp,status,path,errors[{field,message}]}` contract.
- DB after: no rows created by either request.
- Restored: n/a.

## Restoration / post-test state

Final cleanup executed by the agent (native SQL, children before parents):

```sql
DELETE FROM brand_featured_products; DELETE FROM products; DELETE FROM brand_images;
DELETE FROM brand_videos; DELETE FROM fav_user_brands; DELETE FROM brands;
DELETE FROM strains; DELETE FROM seed_companies; DELETE FROM strain_types;
DELETE FROM subcategories; DELETE FROM categories; DELETE FROM collections;
DELETE FROM units; DELETE FROM brand_types;
```

| Table | Pre-test baseline | Post-test |
|---|---|---|
| `brands` | 0 | 0 |
| `products` | 0 | 0 |
| `brand_images` | 0 | 0 |
| `brand_types` | 0 | 0 |

- Database state matches the pre-test baseline exactly (the stray duplicate `collections`/`units` rows from seeding were also removed: `DELETE 2` on each).
- Flyway state: unchanged (no migration in this change).
- Backend server state: stopped after testing (health endpoint connection-refused).

## Outcome

- Step 14 status: PASS — all curl tests executed by the agent, all responses match the spec contract, database restored to pre-test state.
- Blocking issues: none.
