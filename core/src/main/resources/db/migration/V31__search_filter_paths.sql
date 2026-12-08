-- V31: lookup tables for the search filter (ADR15, design 6.5.2).
-- Search compares the rows of iam.resource_policies with a small set of values that Core computes per request
-- (readable ACL ids, clearance, scope values). Two per-resource relations that need a walk are stored here so the
-- search SQL can compare them with plain EXISTS conditions:
--   resource_policy_paths       every policy ancestor of a resource (parent chain), for the path DENY rule
--   resource_dependency_closure every source a resource depends on, directly or through other sources
-- Both are derived data without business rules. Core rewrites them in the same transaction that changes a parent,
-- an acl_id or a dependency (PolicyGraphDao). No trigger or database function maintains them (ADR14).
-- The sentinel ancestor/source id 00000000-0000-0000-0000-000000000000 marks a cycle or a chain deeper than 128;
-- it has no policy row, so the search treats the resource as not allowed, as the per-resource evaluation does.

CREATE TABLE iam.resource_policy_paths (
  resource_id           uuid NOT NULL REFERENCES iam.resource_policies(resource_id) ON DELETE CASCADE,
  ancestor_resource_id  uuid NOT NULL,
  ancestor_acl_id       uuid,
  depth                 smallint NOT NULL CHECK (depth BETWEEN 1 AND 128),
  PRIMARY KEY (resource_id, ancestor_resource_id)
);
CREATE INDEX resource_policy_paths_ancestor_idx ON iam.resource_policy_paths (ancestor_resource_id);
CREATE INDEX resource_policy_paths_acl_idx ON iam.resource_policy_paths (ancestor_acl_id);
COMMENT ON TABLE iam.resource_policy_paths IS
  '자원의 정책 상위 경로(부모 사슬). 검색 SQL이 상위 경로 DENY·차단·보관을 EXISTS로 확인한다. Core가 부모·acl_id 변경 트랜잭션에서 갱신';
COMMENT ON COLUMN iam.resource_policy_paths.ancestor_acl_id IS
  '갱신 시점의 상위 자원 acl_id. 검색 엔진 색인 필드와 정합성 점검용이며, 검색 SQL은 resource_policies의 현재 acl_id를 쓴다';

CREATE TABLE iam.resource_dependency_closure (
  resource_id         uuid NOT NULL REFERENCES iam.secured_resources(id) ON DELETE CASCADE,
  source_resource_id  uuid NOT NULL,
  action              text NOT NULL,
  PRIMARY KEY (resource_id, source_resource_id, action)
);
CREATE INDEX resource_dependency_closure_source_idx ON iam.resource_dependency_closure (source_resource_id);
COMMENT ON TABLE iam.resource_dependency_closure IS
  '출처 의존의 닫힘(직접·간접 출처 전체와 필요한 행위). 검색 SQL이 모든 출처를 읽을 수 있는지 확인한다. Core가 출처 등록·해제 트랜잭션에서 갱신';

CREATE INDEX IF NOT EXISTS resource_policies_acl_idx ON iam.resource_policies (acl_id);
CREATE INDEX IF NOT EXISTS aces_principal_action_idx ON iam.aces (principal_id, action);

GRANT SELECT, INSERT, UPDATE, DELETE ON iam.resource_policy_paths, iam.resource_dependency_closure TO ekl_app;

-- Backfill from the current policies and dependencies (same statements Core runs for a refresh).
WITH RECURSIVE walk(resource_id, node_id, depth) AS (
    SELECT rp.resource_id, rp.parent_resource_id, 1
      FROM iam.resource_policies rp
     WHERE rp.parent_resource_id IS NOT NULL
  UNION ALL
    SELECT w.resource_id, rp.parent_resource_id, w.depth + 1
      FROM walk w JOIN iam.resource_policies rp ON rp.resource_id = w.node_id
     WHERE rp.parent_resource_id IS NOT NULL AND w.depth < 128
) CYCLE node_id SET looped USING trail
INSERT INTO iam.resource_policy_paths (resource_id, ancestor_resource_id, ancestor_acl_id, depth)
SELECT w.resource_id,
       CASE WHEN w.looped OR w.node_id = w.resource_id OR w.depth = 128
            THEN '00000000-0000-0000-0000-000000000000'::uuid ELSE w.node_id END,
       CASE WHEN w.looped OR w.node_id = w.resource_id OR w.depth = 128 THEN NULL ELSE a.acl_id END,
       w.depth
  FROM walk w LEFT JOIN iam.resource_policies a ON a.resource_id = w.node_id
ON CONFLICT DO NOTHING;

WITH RECURSIVE walk(resource_id, source_id, action, depth) AS (
    SELECT d.resource_id, d.depends_on_resource_id, d.required_action, 1
      FROM iam.resource_dependencies d
     WHERE d.released_by_review_id IS NULL
  UNION ALL
    SELECT w.resource_id, d.depends_on_resource_id, d.required_action, w.depth + 1
      FROM walk w JOIN iam.resource_dependencies d ON d.resource_id = w.source_id AND d.released_by_review_id IS NULL
     WHERE w.depth < 128
) CYCLE source_id SET looped USING trail
INSERT INTO iam.resource_dependency_closure (resource_id, source_resource_id, action)
SELECT resource_id,
       CASE WHEN looped OR depth = 128 THEN '00000000-0000-0000-0000-000000000000'::uuid ELSE source_id END,
       action
  FROM walk
ON CONFLICT DO NOTHING;
