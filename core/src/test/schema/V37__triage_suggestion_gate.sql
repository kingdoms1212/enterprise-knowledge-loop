-- V37: VOC 분류 제안을 로컬 LLM으로 (2026-12-28, 기획서 R05·R41·R51, review/retrospective/2026-12-28-voc-triage-llm.md)
-- 분류 제안은 casework.ai_analyses(추가만 되는 기록)에 그대로 쌓고, 사람 확정값은 casework.issues의 *_final 컬럼에 따로 둔다.
-- 여기서는 분류 프롬프트를 평가 관문으로만 켜고 끄기 위한 선언형 제약만 더한다. 업무 규칙은 Core가 맡는다.

-- 1. 분류 평가 항목의 정답(유형·메인 부서). CLASSIFY 묶음만 쓴다
ALTER TABLE eval.eval_items
  ADD COLUMN expected_type text CHECK (expected_type IN ('COMPLAINT','PROPOSAL','REQUEST','INQUIRY')),
  ADD COLUMN expected_department_id uuid REFERENCES iam.departments(id);
COMMENT ON COLUMN eval.eval_items.expected_type IS 'CLASSIFY 평가 정답 유형. 질문(question)은 정제된 VOC 본문';
COMMENT ON COLUMN eval.eval_items.expected_department_id IS 'CLASSIFY 평가 정답 메인 부서';

-- 2. 평가 실행이 잰 분류 프롬프트(CLASSIFY 실행만 채움). 활성화 이력이 이 실행의 PASS를 복합 FK로 가리킨다
ALTER TABLE eval.eval_runs
  ADD COLUMN triage_prompt_id text CHECK (triage_prompt_id IS NULL OR length(btrim(triage_prompt_id)) BETWEEN 1 AND 100),
  ADD CONSTRAINT eval_runs_triage_gate_ref_uq UNIQUE (id, triage_prompt_id, verdict);

-- 3. 조직별 분류 프롬프트 활성화·롤백 이력. 가장 마지막 행이 지금 쓰는 프롬프트, 행이 없으면 키워드 규칙만 쓴다
CREATE TABLE ops.triage_prompt_activations (
  id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id     uuid NOT NULL REFERENCES iam.organizations(id),
  prompt_id           text NOT NULL CHECK (length(btrim(prompt_id)) BETWEEN 1 AND 100),
  previous_prompt_id  text,
  kind                text NOT NULL CHECK (kind IN ('ACTIVATE','ROLLBACK')),
  gate_eval_run_id    uuid,
  -- ACTIVATE면 'PASS'. (실행, 프롬프트, 판정) 복합 FK로 "같은 프롬프트로 잰 PASS 실행"을 선언형으로 강제한다
  gate_verdict        text GENERATED ALWAYS AS (CASE WHEN gate_eval_run_id IS NOT NULL THEN 'PASS' END) STORED,
  reason              text,
  actor_account_id    uuid NOT NULL,
  created_at          timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT triage_prompt_activations_gate_run_chk CHECK ((kind = 'ACTIVATE') = (gate_eval_run_id IS NOT NULL)),
  CONSTRAINT triage_prompt_activations_rollback_reason_chk
    CHECK (kind <> 'ROLLBACK' OR coalesce(length(btrim(reason)), 0) > 0),
  CONSTRAINT triage_prompt_activations_gate_pass_fk FOREIGN KEY (gate_eval_run_id, prompt_id, gate_verdict)
    REFERENCES eval.eval_runs(id, triage_prompt_id, verdict),
  CONSTRAINT triage_prompt_activations_actor_org_fk FOREIGN KEY (actor_account_id, organization_id)
    REFERENCES iam.users(id, organization_id)
);
CREATE INDEX triage_prompt_activations_org_idx ON ops.triage_prompt_activations (organization_id, created_at DESC, id DESC);
COMMENT ON TABLE ops.triage_prompt_activations IS
  '분류 프롬프트 활성화·롤백 이력(R51). 활성화는 그 프롬프트로 잰 CLASSIFY 평가 PASS가 있어야 하고, 롤백은 과거에 활성화된 '
  '프롬프트로만(Core). 응용 계정은 추가만 할 수 있다';
GRANT SELECT, INSERT ON ops.triage_prompt_activations TO ekl_app;
