## ADDED Requirements

### Requirement: Retire brand via DELETE /api/brands/{id}

The system SHALL expose `DELETE /api/brands/{id}` to retire a brand by soft delete. Retirement SHALL preserve the `brands` row and SHALL be represented solely by setting the `deleted_at` value: `deleted_at` is the only retirement marker, while `modified_at` is additionally refreshed by the existing `@PreUpdate` audit callback as audit behaviour, not as a second marker. The system MUST NOT execute any `DELETE` statement against the `brands` table.

On success the system SHALL return HTTP `200 OK` with the retired brand wrapped in the standard `DataResponse`, exposing exactly `id`, `name`, `description`, `email`, `stateLicense`, `brandTypeName` and `adminId`, and SHALL NOT expose audit, lifecycle or social fields. The retired brand SHALL subsequently disappear from list, get-by-id and patch reads through the existing soft-delete restriction.

The status surface of the endpoint SHALL be exactly `{200, 400, 404, 409}`, and the system SHALL process a request in the order binding (`400`) → resolution (`404`) → referential guard (`409`) → retirement (`200`):

- An `{id}` value that cannot be bound to `Long` — non-numeric text or a value outside the signed 64-bit range — SHALL be rejected with HTTP `400 Bad Request` and an error response identifying the `id` field, produced by the existing type-mismatch handling before any brand lookup. This SHALL be the only condition that produces `400` on this endpoint.
- A brand that does not exist, or a brand that was already retired, SHALL be rejected with HTTP `404 Not Found` and the standard error response; missing and already-retired SHALL be indistinguishable.
- A brand that is referenced by at least one non-deleted product SHALL be rejected with HTTP `409 Conflict` and the standard error response whose error field is `general` and whose message states that the brand is used by products; the brand SHALL remain unmodified. The system SHALL NOT produce HTTP `400 Bad Request` for this condition on any code path. Soft-deleted products SHALL NOT block retirement.
- Resolution SHALL precede the referential guard: a missing or already-retired brand SHALL always be reported as `404`, never `409`, even when the guard would also fail.

The referential guard SHALL NOT be serialized against concurrent product creation: the system SHALL NOT lock, retry or compensate for a product creation that is in flight while the brand is retired, and a creation that resolved the brand as live before a concurrent retirement MAY persist a product referencing the just-retired brand.

Duplicate deletion SHALL NOT be arbitrated. The `404` guarantee SHALL apply only to a retry whose resolution begins after a previous retirement committed; two overlapping `DELETE` requests that each resolve the brand before either retirement commits MAY both return `200 OK`. The system SHALL NOT use optimistic locking, any lock, or an affected-row check to arbitrate overlapping deletions.

#### Scenario: Retire a live unreferenced brand

- **WHEN** a client sends `DELETE /api/brands/{id}` for an existing non-deleted brand that no non-deleted product references
- **THEN** the system SHALL return HTTP `200 OK` with the retired brand in the standard `DataResponse`
- **AND** the `brands` row SHALL remain present with `deleted_at` set as the only retirement marker
- **AND** `modified_at` SHALL be refreshed by the existing `@PreUpdate` audit callback

#### Scenario: Retired brand disappears from reads

- **WHEN** a brand has been retired by `DELETE /api/brands/{id}`
- **THEN** the retired brand SHALL be excluded from every list, get-by-id and patch operation performed through the API

#### Scenario: Brand referenced by live products is refused with 409

- **WHEN** a client sends `DELETE /api/brands/{id}` for a brand referenced by at least one non-deleted product
- **THEN** the system SHALL return HTTP `409 Conflict` with the standard error response, error field `general`, and a message stating that the brand is used by products
- **AND** the brand SHALL remain unmodified and still be returned by reads
- **AND** the system SHALL NOT return HTTP `400 Bad Request` for this condition on any code path

#### Scenario: Only soft-deleted products do not block retirement

- **WHEN** a client sends `DELETE /api/brands/{id}` for a brand whose only referencing products are soft-deleted
- **THEN** the system SHALL return HTTP `200 OK` with the retired brand in the standard `DataResponse`

#### Scenario: Unknown or already-retired brand returns 404

- **WHEN** a client sends `DELETE /api/brands/{id}` for an id with no brand, or for a brand that was already retired
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response
- **AND** the response SHALL be indistinguishable between the missing and the already-retired case
- **AND** the system SHALL NOT return HTTP `409 Conflict` for a missing or already-retired brand, even when a non-deleted product still references the retired brand

#### Scenario: Sequential retry after a completed retirement returns 404

- **WHEN** a client re-sends `DELETE /api/brands/{id}` and the resolution of the retry begins after a previous retirement of that brand committed
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response

#### Scenario: Overlapping duplicate deletions are not arbitrated

- **WHEN** two `DELETE /api/brands/{id}` requests overlap, each resolving the brand before either retirement commits
- **THEN** both requests MAY return HTTP `200 OK` with the retired brand
- **AND** neither request SHALL fail because of the overlap
- **AND** the `brands` row SHALL remain present with `deleted_at` set

#### Scenario: Identifier that cannot be bound to Long returns 400

- **WHEN** a client sends `DELETE /api/brands/{id}` with a non-numeric identifier or a numeric identifier outside the signed 64-bit range
- **THEN** the system SHALL return HTTP `400 Bad Request` with an error response identifying the `id` field
- **AND** the system SHALL NOT perform any brand lookup

#### Scenario: Retirement does not wait for in-flight product creations

- **WHEN** a product creation that resolved the brand as live is in flight while `DELETE /api/brands/{id}` retires that brand
- **THEN** the retirement SHALL proceed without waiting for the in-flight creation
- **AND** the system SHALL NOT lock, retry or compensate for that interleaving
