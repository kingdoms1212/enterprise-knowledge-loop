-- V39: 지식 초안의 AI 원안과 사람 수정본을 따로 보존 (2026-12-28, 기획서 R09, 검증계획 T144, review/retrospective/2026-12-28-voc-triage-llm.md)
-- AI 원안은 casework.ai_analyses(task KNOWLEDGE_DRAFT, 추가만 되는 기록)의 output_json에 그대로 둔다.
-- 사람이 고치는 것은 knowledge.knowledge_versions.body다. 초안이 어느 AI 결과에서 나왔는지만 이어 둔다.
-- 선언형 제약만 둔다: 이어 둔 AI 결과는 같은 이슈의 것이어야 하고(복합 FK), AI로 만든 초안은 AI 결과가 있어야 한다.

-- 1. (id, issue_id) 쌍을 가리킬 수 있게
ALTER TABLE casework.ai_analyses
  ADD CONSTRAINT ai_analyses_id_issue_uq UNIQUE (id, issue_id);

-- 2. 초안의 출처: AI(모델 원안으로 만듦) 또는 TEMPLATE(이슈 기록을 그대로 옮긴 틀, AI를 끄거나 AI가 끝내 실패한 경우)
ALTER TABLE knowledge.issue_draft_origins
  ADD COLUMN drafted_by text NOT NULL DEFAULT 'TEMPLATE' CHECK (drafted_by IN ('AI','TEMPLATE')),
  ADD COLUMN ai_analysis_id uuid,
  ADD CONSTRAINT issue_draft_origins_analysis_fk FOREIGN KEY (ai_analysis_id, issue_id)
      REFERENCES casework.ai_analyses (id, issue_id),
  ADD CONSTRAINT issue_draft_origins_ai_has_analysis CHECK (drafted_by = 'TEMPLATE' OR ai_analysis_id IS NOT NULL);
COMMENT ON COLUMN knowledge.issue_draft_origins.drafted_by IS 'AI: 모델 원안으로 만든 초안, TEMPLATE: 이슈 기록 틀(AI 끔·AI 실패)';
COMMENT ON COLUMN knowledge.issue_draft_origins.ai_analysis_id IS '초안을 만들 때의 AI 결과(성공이면 원안, 실패면 실패 기록). 원안은 바뀌지 않는다';
