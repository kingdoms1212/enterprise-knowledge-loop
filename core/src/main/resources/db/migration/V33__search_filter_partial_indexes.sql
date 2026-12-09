-- V33: partial indexes for the search filter's "not archived / not disposed" checks (design 6.5.2).
-- The filter asks, for every candidate resource, whether it is an archived folder or a disposed document. Archived
-- folders and disposed documents are few, so PostgreSQL planned these checks as a loop over all of them per
-- candidate: 18,001 candidates x 180 archived folders = 3.2M comparisons, about 1 s of a 100k-resource search
-- (review/acl-oid, execution plan 2026-12-09). An index holding only the archived/disposed ids turns each check into
-- one small index lookup.
CREATE INDEX document_folders_archived_idx ON intake.document_folders (id) WHERE archived_at IS NOT NULL;
CREATE INDEX documents_disposed_idx ON intake.documents (id) WHERE disposed_at IS NOT NULL;
