## MODIFIED Requirements

### Requirement: Resolution of the references a product depends on

A product SHALL only be created while every entity it references is resolvable at that instant. The system SHALL resolve the supplied `collectionId`, `categoryId`, `subcategoryId`, `brandId`, `strainId`, `formatUnitId` and `contentUnitId` at creation time, and SHALL reject the creation with HTTP `404 Not Found` and a descriptive standard error response naming the offending reference when any of them cannot be resolved at that instant.

Resolvability is defined per reference type, according to which of them support soft-deletion:

- `collectionId`, `categoryId`, `subcategoryId`, `formatUnitId` and `contentUnitId` refer to reference data that has no deletion state; the only failure mode SHALL be that the referenced entity does not exist.
- `brandId` and `strainId` refer to soft-deletable entities; the failure modes SHALL be that the referenced entity does not exist **or** that it is soft-deleted. A soft-deleted brand or strain SHALL be treated exactly as if it did not exist.

A request rejected because a reference cannot be resolved SHALL NOT create any product.

Once a product is committed, its reference set is frozen history. A later soft-deletion of a referenced entity SHALL NOT delete, hide, invalidate or mutate the committed product, and the system SHALL NOT re-run any referential validation retroactively against it. A live product that references a soft-deleted brand is an accepted stale-reference state, not a defect: product reads and updates SHALL degrade gracefully and SHALL NOT fail because the referenced brand is no longer resolvable.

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

#### Scenario: A live product may reference a soft-deleted brand

- **WHEN** a brand referenced by an already-committed live product is soft-deleted
- **THEN** the product SHALL remain live and unchanged: the system SHALL NOT delete, hide, invalidate or mutate it because of the brand's soft-deletion

#### Scenario: Product reads and updates degrade gracefully with a stale brand reference

- **WHEN** a live product references a brand that is no longer resolvable because it has been soft-deleted
- **THEN** product reads and updates SHALL NOT fail because of the brand's state
- **AND** the system SHALL NOT block reading or updating the product for that reason

#### Scenario: The referential guard is never re-run retroactively

- **WHEN** a brand referenced by an already-committed live product is soft-deleted
- **THEN** the system SHALL NOT re-evaluate the product's references against current catalog state
- **AND** the system SHALL NOT reject, undo or compensate the committed product
