## MODIFIED Requirements

### Requirement: Resolution of the references a product depends on

A product SHALL only be created when every entity it references can be resolved at the instant the creation transaction resolves it. The system SHALL resolve the supplied `collectionId`, `categoryId`, `subcategoryId`, `brandId`, `strainId`, `formatUnitId` and `contentUnitId`, and SHALL reject the creation with HTTP `404 Not Found` and a descriptive standard error response naming the offending reference when any of them cannot be resolved.

Resolvability is defined per reference type, according to which of them support soft-deletion:

- `collectionId`, `categoryId`, `subcategoryId`, `formatUnitId` and `contentUnitId` refer to reference data that has no deletion state; the only failure mode SHALL be that the referenced entity does not exist.
- `brandId` and `strainId` refer to soft-deletable entities; the failure modes SHALL be that the referenced entity does not exist **or** that it is soft-deleted. A soft-deleted brand or strain SHALL be treated exactly as if it did not exist.

Resolvability is an explicit **creation-time** condition: a soft-deleted `brandId` or `strainId` SHALL be treated as non-existent at creation time only. Once a product has been created, the subsequent retirement of a referenced brand or strain SHALL NOT invalidate the product: the soft-deleted row stays present, so the product row survives and its foreign keys remain satisfied.

A request rejected because a reference cannot be resolved SHALL NOT create any product.

**Concurrency exception.** Resolution and retirement are not serialized: a creation that resolved a **live** brand and commits **after** a concurrent retirement MAY persist a live product referencing the just-retired brand. The system SHALL accept this without treating it as a violated invariant, and SHALL NOT detect, repair, report, back-fill or retry it.

#### Scenario: Unknown collection, category, subcategory or unit reference

- **WHEN** a client sends `POST /api/products` with a `collectionId`, `categoryId`, `subcategoryId`, `formatUnitId` or `contentUnitId` that does not exist
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response naming the unresolved reference
- **AND** no product SHALL be created

#### Scenario: Unknown brand or strain reference

- **WHEN** a client sends `POST /api/products` with a `brandId` or `strainId` that does not exist
- **THEN** the system SHALL return HTTP `404 Not Found` with the standard error response naming the unresolved reference
- **AND** no product SHALL be created

#### Scenario: Soft-deleted brand or strain reference

- **WHEN** a client sends `POST /api/products` with a `brandId` or `strainId` that identifies a soft-deleted brand or strain
- **THEN** the system SHALL treat that reference as non-existent and return HTTP `404 Not Found` with the standard error response
- **AND** no product SHALL be created

#### Scenario: Product keeps referencing a brand retired afterwards

- **WHEN** a product was created with a live `brandId` and that brand is retired after the creation committed
- **THEN** the product SHALL remain present and unchanged, and the system SHALL NOT treat the product as invalidated
- **AND** the retired brand's row SHALL remain present so the product's foreign key remains satisfied

#### Scenario: Brand retired concurrently with product creation

- **WHEN** a product creation resolves a live brand and commits after a concurrent retirement of that brand
- **THEN** the creation MAY return HTTP `201 Created` with the product persisting and referencing the just-retired brand
- **AND** the system SHALL NOT return an error for that interleaving
- **AND** the system SHALL NOT detect, repair, report, back-fill or retry the persisted reference
