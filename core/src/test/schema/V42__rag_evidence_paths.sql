-- V42: GraphRAG 근거 경로 (2026-12-28, S077)
-- 지식그래프로 찾은 후보마다 "어느 검색 결과(씨앗) → 어떤 개념 → 어떤 관계들 → 어떤 개념 → 이 후보"였는지를 id로 남긴다.
-- 이름은 저장하지 않는다. 추적 화면이 볼 때마다 보는 사람의 권한으로 씨앗·관계 출처·후보를 다시 확인한 뒤 이름을 붙인다.
-- 선언형 제약만 둔다.

CREATE TABLE ops.rag_request_paths (
  request_id        uuid NOT NULL REFERENCES ops.rag_requests(id) ON DELETE CASCADE,
  rank              integer NOT NULL CHECK (rank >= 1),
  chunk_id          uuid NOT NULL REFERENCES knowledge.chunks(id),
  seed_revision_id  uuid NOT NULL REFERENCES knowledge.index_revisions(id),
  via_entity_id     uuid NOT NULL REFERENCES knowledge.graph_entities(id),
  relation_ids      uuid[] NOT NULL CHECK (cardinality(relation_ids) <= 3 AND array_position(relation_ids, NULL) IS NULL),
  reached_entity_id uuid NOT NULL REFERENCES knowledge.graph_entities(id),
  PRIMARY KEY (request_id, rank)
);

COMMENT ON TABLE ops.rag_request_paths IS
  '그래프 후보(RETRIEVED 단계 rank와 같은 번호)의 근거 경로. 관계는 knowledge.graph_relations id 순서. 이름·본문은 저장하지 않는다';

GRANT SELECT, INSERT, DELETE ON ops.rag_request_paths TO ekl_app;
