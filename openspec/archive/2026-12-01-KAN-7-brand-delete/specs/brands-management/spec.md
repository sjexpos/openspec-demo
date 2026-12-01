## ADDED Requirements

### Requirement: Delete brand via DELETE /api/brands/{brandId}

The system SHALL expose `DELETE /api/brands/{brandId}` to soft-delete a brand. The operation SHALL accept no request body and, on success, SHALL return HTTP `200 OK` with the standard `DataResponse` wrapping a removal payload that reports the deleted brand's `id`, `name`, `description`, `email`, `stateLicense`, `brandTypeName`, `logoImageUrl`, `adminId` and `enabled`, and SHALL NOT include audit fields. The system SHALL NOT return `204 No Content` for this operation.

The delete SHALL resolve the brand through the same exclusive locking read shared by every brand write path, which observes only live (non-deleted) rows. A brand that does not exist or is already soft-deleted SHALL return HTTP `404 Not Found` with the standard error response, and this `404` SHALL take priority over the referential guard: a missing or already-deleted brand SHALL never be reported as `409`, even when a live product still references it.

After a live brand is resolved, the system SHALL evaluate the referential guard before any mutation. When at least one live (non-deleted) product references the brand, the system SHALL return HTTP `409 Conflict` with the standard error response and SHALL write nothing. Only live products block the delete: soft-deleted products, `brand_images`, `brand_videos`, `brand_featured_products` and `fav_user_brands` references SHALL NOT block it (`fav_user_brands` carries a schema-only reference with no enforced foreign key).

On success the system SHALL set the brand's `deletedAt` to a timestamp, SHALL refresh its modification timestamp, SHALL leave `deletedBy` unset, SHALL NOT physically remove the row, and SHALL NOT modify any product or any child row. A malformed (non-numeric) `brandId` SHALL return HTTP `400 Bad Request` via the existing type-mismatch handling before any lookup is performed.

#### Scenario: Successful delete of an unreferenced brand

- **WHEN** a client sends `DELETE /api/brands/{brandId}` for an existing brand that is not soft-deleted and is not referenced by any live product
- **THEN** the system SHALL return HTTP `200 OK` with the standard `DataResponse` whose payload reports the brand's `id`, `name`, `description`, `email`, `stateLicense`, `brandTypeName`, `logoImageUrl`, `adminId` and `enabled`, and no audit fields
- **AND** the brand's `deletedAt` SHALL be set and its modification timestamp refreshed, while `deletedBy` remains unset
- **AND** a subsequent `GET /api/brands/{brandId}` SHALL return HTTP `404 Not Found` and the brand SHALL be excluded from brand listings

#### Scenario: Delete of a non-existent brand

- **WHEN** a client sends `DELETE /api/brands/{brandId}` for an id that does not match any brand
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response

#### Scenario: Delete of an already soft-deleted brand

- **WHEN** a client sends `DELETE /api/brands/{brandId}` for a brand that has already been soft-deleted, such as a double submit or a retry of the same request
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response
- **AND** no additional write SHALL occur

#### Scenario: Not found takes priority over the referential guard

- **WHEN** a client sends `DELETE /api/brands/{brandId}` for a brand that is already soft-deleted while a live product still references it
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response
- **AND** the system SHALL NOT return HTTP `409 Conflict` for this request

#### Scenario: Live product referencing the brand blocks the delete

- **WHEN** a client sends `DELETE /api/brands/{brandId}` for a live brand that is referenced by at least one live (non-deleted) product
- **THEN** the system SHALL return HTTP `409 Conflict` with the standard error response
- **AND** the system SHALL write nothing: the brand SHALL remain retrievable with its `deletedAt` unset

#### Scenario: Only soft-deleted products reference the brand

- **WHEN** a client sends `DELETE /api/brands/{brandId}` for a live brand whose only referencing products are soft-deleted
- **THEN** the system SHALL return HTTP `200 OK` and soft-delete the brand

#### Scenario: Non-product references do not block the delete

- **WHEN** a client sends `DELETE /api/brands/{brandId}` for a live brand referenced by rows in `brand_images`, `brand_videos`, `brand_featured_products` or `fav_user_brands` (a schema-only reference with no enforced foreign key) and by no live product
- **THEN** the system SHALL return HTTP `200 OK` and soft-delete the brand
- **AND** those referencing rows SHALL remain present and their references SHALL remain valid

#### Scenario: Two concurrent deletes yield one success and one not found

- **WHEN** two clients send `DELETE /api/brands/{brandId}` for the same live brand concurrently
- **THEN** exactly one request SHALL return HTTP `200 OK` and the other SHALL return HTTP `404 Not Found`
- **AND** neither request SHALL return HTTP `409 Conflict` or `500`
- **AND** the soft-delete SHALL be written exactly once

#### Scenario: Update overlapping a committed delete does not resurrect the brand

- **WHEN** a `PATCH /api/brands/{brandId}` request overlaps a `DELETE /api/brands/{brandId}` request whose soft-delete commits first
- **THEN** the `PATCH` SHALL return HTTP `404 Not Found` and SHALL write nothing
- **AND** the brand SHALL remain soft-deleted; no ordering of concurrent `PATCH` and `DELETE` requests SHALL leave the brand live again

#### Scenario: Malformed brand identifier

- **WHEN** a client sends `DELETE /api/brands/{brandId}` with a non-numeric `brandId`
- **THEN** the system SHALL return HTTP `400 Bad Request` via the existing type-mismatch handling
- **AND** the system SHALL perform no brand lookup and no write

#### Scenario: The deleted brand row is never physically removed

- **WHEN** a brand delete succeeds
- **THEN** the underlying row SHALL remain present in the `brands` table with its `deletedAt` set
- **AND** the system SHALL NOT remove the row from the database

## MODIFIED Requirements

### Requirement: Update brand via PATCH /api/brands/{brandId}

The system SHALL expose `PATCH /api/brands/{brandId}` to partially or fully update a non-deleted brand and return HTTP `200 OK` with the updated brand in the standard `DataResponse`. The update request SHALL accept any subset of the creatable fields, and the system SHALL change only the fields that are provided in the request, leaving all other fields unchanged. If no non-deleted brand exists for the given identifier, the system SHALL return HTTP `404 Not Found`. Validation rules SHALL apply to any provided field.

The update SHALL resolve the brand through the same exclusive locking read used by the brand delete path, so that an update overlapping a committed soft-delete observes no live row and returns HTTP `404 Not Found` without writing anything. No brand write path SHALL ever clear `deletedAt`: the column SHALL transition from unset to a timestamp only, and no un-delete operation exists.

#### Scenario: Partial update of existing brand

- **WHEN** a client sends a `PATCH /api/brands/{brandId}` request providing only a subset of fields for an existing non-deleted brand
- **THEN** the system SHALL update only the provided fields
- **AND** the system SHALL return HTTP `200 OK` with the updated brand while leaving all non-provided fields unchanged

#### Scenario: Update brand with non-existent id

- **WHEN** a client sends `PATCH /api/brands/{brandId}` for an id that does not exist
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response

#### Scenario: Update soft-deleted brand

- **WHEN** a client sends `PATCH /api/brands/{brandId}` for a brand that has been soft-deleted
- **THEN** the system SHALL treat the brand as not found
- **AND** the system SHALL return HTTP `404 Not Found` with the standard error response

#### Scenario: Update brand with invalid provided value

- **WHEN** a client sends `PATCH /api/brands/{brandId}` providing a value that violates the field validation rules
- **THEN** the system SHALL reject the request with HTTP `400 Bad Request` and the standard validation error

#### Scenario: Update overlapping a committed delete returns not found

- **WHEN** a brand's soft-delete commits while a `PATCH /api/brands/{brandId}` request for that brand is in flight, including when the update starts while the delete still holds the row lock
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response
- **AND** the system SHALL write nothing and the brand SHALL remain soft-deleted

#### Scenario: deleted_at is never cleared by an update

- **WHEN** any brand update is applied through the API
- **THEN** the persisted `deletedAt` SHALL NOT transition from a set timestamp back to unset
- **AND** no update SHALL represent a previously soft-deleted brand as live again

### Requirement: Standard error response shape

The system SHALL return all error responses for the brand endpoints in the shape produced by the existing `GlobalExceptionHandler` and `ErrorResponse` contract. Validation failures on create or update SHALL return HTTP `400 Bad Request` and MUST produce error responses identifying the failing fields. Missing or soft-deleted brands identified by id SHALL return HTTP `404 Not Found`, and the system SHALL include the detail in the standard error response. A business conflict — a delete rejected because at least one live product references the brand — SHALL return HTTP `409 Conflict` with the standard error response reporting the conflict on the `general` field. An unexpected data-integrity violation raised by the persistence layer during a brand operation SHALL return HTTP `409 Conflict` with the standard error response reporting a `data_integrity` field and a fixed, sanitized message; the raw exception detail SHALL be logged server-side and SHALL NOT appear in the response. Upstream blob-store failures on brand image upload-target creation SHALL return HTTP `502 Bad Gateway` with the standard error response and a fixed client-facing message that SHALL NOT echo the upstream error text, URL, or signature material.

#### Scenario: Validation failure returns field errors

- **WHEN** the system rejects a brand create or update request due to validation failure
- **THEN** the system SHALL return HTTP `400 Bad Request` with a standard error response listing the offending fields

#### Scenario: Not found returns standard error response

- **WHEN** the system cannot resolve a brand because it does not exist or is deleted
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response and include a descriptive message

#### Scenario: Business conflict returns 409 on the general field

- **WHEN** a brand delete is rejected because at least one live product references the brand
- **THEN** the system SHALL return HTTP `409 Conflict` with the standard error response reporting the conflict on the `general` field with a descriptive message

#### Scenario: Data-integrity violation returns a sanitized 409

- **WHEN** the persistence layer raises an unexpected data-integrity violation during a brand operation
- **THEN** the system SHALL return HTTP `409 Conflict` with the standard error response reporting a `data_integrity` field and a fixed, sanitized message
- **AND** the response SHALL NOT contain SQL statements, database constraint names, or stack traces
- **AND** the raw exception detail SHALL be logged server-side and never returned to the client

#### Scenario: Blob store failure returns fixed-message 502

- **WHEN** the blob store fails while issuing a brand image upload target
- **THEN** the system SHALL return HTTP `502 Bad Gateway` with the standard error response
- **AND** the response message SHALL be a fixed string that contains no upload URL, signature material, or upstream error text
