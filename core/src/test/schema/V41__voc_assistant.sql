-- V41: VOC 처리 도우미 실행·단계·제안 기록 (2026-12-28, 기획서 R60, review/agent/2026-12-28-voc-assistant-risk-review.md)
-- 도우미는 업무 데이터를 바꾸지 않는다. 실행(runs)과 단계(steps)는 기록이고, 제안(proposals)은 담당자가 승인해야
-- Core가 기존 업무 API로 실행한다. 여기서는 선언형 제약만 둔다(상태 전이·권한 판단은 Core).

-- 1. 실행: 담당자 한 사람이 이슈 하나에 대해 돌린 한 번
CREATE TABLE ops.assistant_runs (
  id                  uuid PRIMARY KEY,
  organization_id     uuid NOT NULL REFERENCES iam.organizations(id),
  issue_id            uuid NOT NULL REFERENCES casework.issues(id),
  actor_account_id    uuid NOT NULL,
  actor_assignment_id uuid NOT NULL,
  policy_epoch        bigint NOT NULL,
  issue_version       bigint NOT NULL,
  prompt_version      text NOT NULL CHECK (length(btrim(prompt_version)) BETWEEN 1 AND 100),
  model               text,
  state               text NOT NULL DEFAULT 'RUNNING'
                      CHECK (state IN ('RUNNING','PROPOSED','NO_PROPOSAL','STOPPED','FAILED')),
  stop_reason         text CHECK (stop_reason IS NULL OR length(stop_reason) BETWEEN 1 AND 60),
  steps               integer NOT NULL DEFAULT 0 CHECK (steps BETWEEN 0 AND 6),
  started_at          timestamptz NOT NULL DEFAULT now(),
  finished_at         timestamptz,
  CONSTRAINT assistant_runs_finished_chk CHECK ((state = 'RUNNING') = (finished_at IS NULL)),
  CONSTRAINT assistant_runs_stop_reason_chk CHECK (state IN ('STOPPED','FAILED') OR stop_reason IS NULL),
  CONSTRAINT assistant_runs_actor_org_fk FOREIGN KEY (actor_account_id, organization_id)
    REFERENCES iam.users(id, organization_id)
);
-- 한 사람이 한 이슈에서 동시에 두 번 돌리지 않는다
CREATE UNIQUE INDEX assistant_runs_one_running_uq ON ops.assistant_runs (issue_id, actor_account_id) WHERE state = 'RUNNING';
CREATE INDEX assistant_runs_issue_idx ON ops.assistant_runs (issue_id, actor_account_id, started_at DESC);
COMMENT ON TABLE ops.assistant_runs IS
  'VOC 처리 도우미 실행(R60). 도구는 실행한 담당자 본인 세션 권한으로만 돌고(도우미 전용 계정 없음), 세션 문맥이나 '
  '조직 권한 판 번호(policy_epoch)가 바뀌면 멈춘다(Core)';

-- 2. 단계: 도구 요청 하나 또는 최종 답 하나. 추가만 한다
CREATE TABLE ops.assistant_steps (
  run_id        uuid NOT NULL REFERENCES ops.assistant_runs(id),
  step_no       integer NOT NULL CHECK (step_no BETWEEN 1 AND 6),
  kind          text NOT NULL CHECK (kind IN ('TOOL','FINAL','ERROR','STOP')),
  tool          text CHECK (tool IN ('search','similar_issues','open_issue')),
  argument      text CHECK (argument IS NULL OR length(argument) <= 200),
  outcome       text NOT NULL CHECK (length(outcome) BETWEEN 1 AND 60),
  results       jsonb NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(results) = 'array'),
  flags         text[] NOT NULL DEFAULT '{}',
  latency_ms    integer NOT NULL CHECK (latency_ms >= 0),
  created_at    timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (run_id, step_no),
  -- 도구 단계엔 도구 이름이 있고, 최종 답·오류엔 없다. 멈춤(STOP)은 반복된 도구 이름을 남길 수 있다
  CONSTRAINT assistant_steps_tool_chk
    CHECK ((kind <> 'TOOL' OR tool IS NOT NULL) AND (kind NOT IN ('FINAL','ERROR') OR tool IS NULL))
);
COMMENT ON TABLE ops.assistant_steps IS
  '도우미 단계 기록. results는 그때 실행자 권한으로 걸러진 결과의 key·종류·id·제목만(본문은 남기지 않음). '
  '응용 계정은 추가만 할 수 있다';
COMMENT ON COLUMN ops.assistant_steps.results IS '[{key, kind, id, title}] — 다시 보여 줄 때 보는 사람 권한으로 또 거른다';

-- 3. 제안: 실행마다 많아야 하나. 승인하면 승인자 권한으로 기존 업무 API가 실행된다
CREATE TABLE ops.assistant_proposals (
  id              uuid PRIMARY KEY,
  run_id          uuid NOT NULL UNIQUE REFERENCES ops.assistant_runs(id),
  organization_id uuid NOT NULL REFERENCES iam.organizations(id),
  issue_id        uuid NOT NULL REFERENCES casework.issues(id),
  kind            text NOT NULL CHECK (kind IN ('DECISION','KNOWLEDGE','TRIAGE')),
  before_value    jsonb NOT NULL,
  after_value     jsonb NOT NULL,
  reason          text NOT NULL CHECK (length(btrim(reason)) BETWEEN 1 AND 500),
  evidence        jsonb NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(evidence) = 'array'),
  issue_version   bigint NOT NULL,
  state           text NOT NULL DEFAULT 'PROPOSED' CHECK (state IN ('PROPOSED','APPROVED','REJECTED','STALE')),
  decided_by      uuid,
  decided_at      timestamptz,
  decision_note   text CHECK (decision_note IS NULL OR length(decision_note) <= 2000),
  created_at      timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT assistant_proposals_decided_chk
    CHECK ((state = 'PROPOSED') = (decided_by IS NULL) AND (decided_by IS NULL) = (decided_at IS NULL)),
  CONSTRAINT assistant_proposals_reject_note_chk
    CHECK (state <> 'REJECTED' OR coalesce(length(btrim(decision_note)), 0) > 0),
  CONSTRAINT assistant_proposals_decider_org_fk FOREIGN KEY (decided_by, organization_id)
    REFERENCES iam.users(id, organization_id)
);
CREATE INDEX assistant_proposals_issue_idx ON ops.assistant_proposals (issue_id, created_at DESC);
COMMENT ON TABLE ops.assistant_proposals IS
  '도우미 제안(R60). before_value/after_value를 나란히 보여 주고, 승인 시 issue_version이 지금 이슈와 다르면 STALE. '
  '공유 범위·권한 변경 제안은 없다';

GRANT SELECT, INSERT, UPDATE ON ops.assistant_runs TO ekl_app;
GRANT SELECT, INSERT ON ops.assistant_steps TO ekl_app;
GRANT SELECT, INSERT, UPDATE ON ops.assistant_proposals TO ekl_app;
