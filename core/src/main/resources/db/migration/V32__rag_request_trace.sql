-- V32: search trace (검색 검증 화면). Each question already keeps its status, latency and the chunks of each stage
-- (RETRIEVED, RERANKED, CONTEXT, CITED). This adds what is needed to explain one question stage by stage:
--   rag_requests        retrieval configuration label, size of the permission filter, per-stage latency,
--                       generation mode and flags (token counts go to the existing token_usage column)
--   rag_request_sources keyword and vector positions of each retrieved chunk before RRF
-- No question text or chunk text is stored. The trace screen shows chunk text only to a viewer who can read the
-- resource now (checked per request), and every trace view is written to audit.audit_events.

ALTER TABLE ops.rag_requests
  ADD COLUMN retrieval_config  text,
  ADD COLUMN filter_acl_count  integer,
  ADD COLUMN stage_ms          jsonb,
  ADD COLUMN generation_mode   text,
  ADD COLUMN flags             text[];
COMMENT ON COLUMN ops.rag_requests.retrieval_config IS 'FTS · HYBRID_RULE · HYBRID_MODEL (retrieval_config_hash의 읽을 수 있는 이름)';
COMMENT ON COLUMN ops.rag_requests.filter_acl_count IS '검색 가능 ACL OID 수(SearchFilter.searchAclIds). 자원 수 아님';
COMMENT ON COLUMN ops.rag_requests.stage_ms IS '단계별 지연(ms): filter, embed, search, rerank, generate';

ALTER TABLE ops.rag_request_sources
  ADD COLUMN keyword_rank integer,
  ADD COLUMN vector_rank  integer;
COMMENT ON COLUMN ops.rag_request_sources.keyword_rank IS 'RETRIEVED 단계: RRF 전 키워드 순위(없으면 키워드로 걸리지 않음)';
COMMENT ON COLUMN ops.rag_request_sources.vector_rank IS 'RETRIEVED 단계: RRF 전 벡터 순위(없으면 벡터로 걸리지 않음)';

CREATE INDEX rag_requests_org_created_idx ON ops.rag_requests (organization_id, created_at DESC);
