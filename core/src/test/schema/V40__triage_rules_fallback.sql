-- V40: 분류 방식을 키워드 규칙으로 되돌리기 (2026-12-28, 기획서 R51, review/retrospective/2026-12-28-voc-triage-llm.md)
-- 활성 분류 프롬프트를 끄고 키워드 규칙만 쓰는 상태도 같은 이력(ops.triage_prompt_activations)에 남긴다.
-- kind = 'RULES'이면 prompt_id가 없다(규칙 방식). 관문 없이 언제든 할 수 있고(더 보수적인 쪽), 사유는 필수.
-- 선언형 제약만 쓴다(업무 규칙은 Core).
ALTER TABLE ops.triage_prompt_activations ALTER COLUMN prompt_id DROP NOT NULL;
ALTER TABLE ops.triage_prompt_activations DROP CONSTRAINT triage_prompt_activations_kind_check;
ALTER TABLE ops.triage_prompt_activations ADD CONSTRAINT triage_prompt_activations_kind_check
  CHECK (kind IN ('ACTIVATE', 'ROLLBACK', 'RULES'));
ALTER TABLE ops.triage_prompt_activations ADD CONSTRAINT triage_prompt_activations_rules_prompt_chk
  CHECK ((kind = 'RULES') = (prompt_id IS NULL));
ALTER TABLE ops.triage_prompt_activations DROP CONSTRAINT triage_prompt_activations_rollback_reason_chk;
ALTER TABLE ops.triage_prompt_activations ADD CONSTRAINT triage_prompt_activations_reason_chk
  CHECK (kind = 'ACTIVATE' OR coalesce(length(btrim(reason)), 0) > 0);
COMMENT ON TABLE ops.triage_prompt_activations IS
  '분류 방식 이력(R51). ACTIVATE는 그 프롬프트로 잰 CLASSIFY 평가 PASS가 있어야 하고, ROLLBACK은 과거에 활성화된 '
  '프롬프트로만, RULES(prompt_id 없음)는 키워드 규칙으로 되돌리기로 관문 없이 사유와 함께(Core). 가장 최근 행이 현재 방식. '
  '응용 계정은 추가만 할 수 있다';
