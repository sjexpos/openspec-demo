# Step N+2 — Manual Endpoint Testing (curl) Report

Change: `kan-7-delete-brand-endpoint` (`DELETE /api/brands/{id}`)
Date: 2026-12-02
Agent: opsx-apply (executed every curl itself; no delegation)

## 1. Pre-test state (12.1)

- Backend: started with `AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test
  AWS_S3_PATH_STYLE_ACCESS=true mvn -Dspotbugs.skip=true spring-boot:run`
  (first attempt without AWS env failed at `assetEventsContainer` SQS startup; with the
  documented env the app started in ~5 s).
- Health: `curl -s localhost:8080/actuator/health` → `"status":"UP"` (db `UP`).
- Database `demo_kan7` baseline: `brands` 0, `products` 0, `brand_types` 0.
- Seeded `brand_types`: `INSERT INTO brand_types (name) VALUES ('grower')` → id 1.

## 2. Test 200 (12.2)

Seed via API:

```bash
curl -s -X POST http://localhost:8080/api/brands -H 'Content-Type: application/json' \
  -d '{"name":"curl-brand-a","description":"Premium cannabis products","email":"curla@yopmail.com","stateLicense":"CAL-2026-001","brandTypeName":"grower","logoImageUrl":"https://example.com/logo.png","adminId":7,"enabled":true}'
# → {"data":{"id":1,...}} (HTTP 201)
```

Command:

```bash
curl -i -X DELETE http://localhost:8080/api/brands/1
```

Real response (HTTP 200):

```http
HTTP/1.1 200
Content-Type: application/json

{"data":{"id":1,"name":"curl-brand-a","description":"Premium cannabis products","email":"curla@yopmail.com","stateLicense":"CAL-2026-001","brandTypeName":"grower","adminId":7}}
```

Exactly the seven fields (`id`, `name`, `description`, `email`, `stateLicense`,
`brandTypeName`, `adminId`); no audit/lifecycle/social fields.

DB-after:

```text
SELECT id, name, deleted_at IS NOT NULL AS retired, modified_at FROM brands WHERE id = 1;
 1 | curl-brand-a | t | 2026-12-02 00:44:32.838587
```

Row present, `deleted_at` set, `modified_at` refreshed. Restored action: kept for the
404-retry check below; full cleanup at the end.

## 3. Test 404 — sequential retry + unknown (12.3)

```bash
curl -i -X DELETE http://localhost:8080/api/brands/1        # retry after completion
```

Real response: `HTTP/1.1 404` with

```json
{"timestamp":"2026-12-02T00:44:35.480532483Z","status":404,"path":"/api/brands/1","errors":[{"field":"general","message":"Brand not found with ID: 1"}]}
```

```bash
curl -i -X DELETE http://localhost:8080/api/brands/999999   # unknown id
```

Real response: `HTTP/1.1 404` with

```json
{"timestamp":"2026-12-02T00:44:35.499596741Z","status":404,"path":"/api/brands/999999","errors":[{"field":"general","message":"Brand not found with ID: 999999"}]}
```

Both `404` with the standard error shape. DB unchanged.

## 4. Test 409 (12.4)

Seeded brand id 2 via API (`curl-brand-used`), then reference rows via SQL
(collections 1, categories 1, subcategories 1, units 1/2, strain_types 1,
seed_companies 1, strains 1) and:

```sql
INSERT INTO products (ocpc, title, collection_id, category_id, subcategory_id, brand_id,
  strain_id, format_value, format_unit_id, content_value, content_unit_id)
VALUES ('OCPC-CURL-001','Gummies',1,1,1,2,1,10,1,100,2);
```

Command:

```bash
curl -i -X DELETE http://localhost:8080/api/brands/2
```

Real response: `HTTP/1.1 409` with

```json
{"timestamp":"2026-12-02T00:44:48.972186188Z","status":409,"path":"/api/brands/2","errors":[{"field":"general","message":"Brand 2 cannot be deleted because it is used by products"}]}
```

Error field `general`, message states the brand is used by products. Brand unchanged:

```bash
curl -s http://localhost:8080/api/brands/2
# → HTTP 200 with full brand body (name curl-brand-used)
```

E6 companion (same brand, product withdrawn): `UPDATE products SET deleted_at = now()
WHERE id = 1;` then `DELETE /api/brands/2` → real `HTTP/1.1 200` with the seven-field
body. Soft-deleted products do not block retirement.

E8 companion (precedence): brand 3 (`curl-brand-ret`) + live product 2, brand retired
directly via `UPDATE brands SET deleted_at = now() WHERE id = 3`, then
`DELETE /api/brands/3` → real `HTTP/1.1 404`
(`Brand not found with ID: 3`), not `409`, while the product row stays live
(`SELECT id, deleted_at IS NULL FROM products WHERE brand_id = 3` → `2 | t`).
Resolution precedes the guard; E9 (product unchanged on 409) holds by the same query.

## 5. Test 400 — non-numeric and 64-bit overflow (12.5)

```bash
curl -i -X DELETE http://localhost:8080/api/brands/abc
```

Real response: `HTTP/1.1 400` with

```json
{"timestamp":"2026-12-02T00:44:35.512469563Z","status":400,"path":"/api/brands/abc","errors":[{"field":"id","message":"Invalid value for parameter: id"}]}
```

```bash
curl -i -X DELETE http://localhost:8080/api/brands/9223372036854775808
```

Real response: `HTTP/1.1 400` with

```json
{"timestamp":"2026-12-02T00:44:35.523648636Z","status":400,"path":"/api/brands/9223372036854775808","errors":[{"field":"id","message":"Invalid value for parameter: id"}]}
```

Both `400`, error field `id`, no brand lookup (existing type-mismatch handler).

## 6. Restoration (12.6)

All curl-created rows removed in FK-safe order (products before brands):

```sql
DELETE FROM products; DELETE FROM strains; DELETE FROM seed_companies;
DELETE FROM strain_types; DELETE FROM brands; DELETE FROM subcategories;
DELETE FROM categories; DELETE FROM collections; DELETE FROM units;
DELETE FROM brand_types;
```

Post-test state table:

| Indicator | Pre-test | Post-test |
|---|---|---|
| `brands` count | 0 | 0 |
| `products` count | 0 | 0 |
| `brand_types` count | 0 | 0 |

State-restored flag: **true**.

## 7. Flyway and backend state

- Flyway `demo_kan7`: V0.1.0, V0.1.1 (unchanged; no migration added by this change).
- Backend: left running on `:8080` for the session; health `UP` at start and end.
- OpenAPI: `GET /api-docs` → `paths['/api/brands/{id}']` methods include `delete`;
  delete responses exactly `['200', '400', '404', '409']` (both success entries say
  `200`, never `204`).

## 8. Outcome

All curl tests passed, database restored to baseline, this report exists.
Step N+2 complete.
