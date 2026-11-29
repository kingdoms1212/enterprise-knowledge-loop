-- Enterprise Knowledge Loop · V29 · VOC 한 건 = 이슈 한 건(이슈 1:1 모델)
-- 기준: 아키텍처설계서 ADR18, Core 규칙 CR92~CR96, 회고 기록 review/retrospective/2026-11-29-voc-case-issue-model.md
--
-- 이전: intake.voices(접수, 보호 자원 VOICE)와 casework.cases(처리, 보호 자원 CASE)가 따로 있고
--       분류 때 Case를 만들거나 기존 Case에 연결했다(case_voices, 1:N). Case는 Voice READ에 의존했다.
-- 이후: casework.issues 하나(보호 자원 ISSUE). 접수·정제·분석·분류·처리·종결이 같은 행의 상태 전이다.
--       원문은 이슈 안의 원문 영역(raw_blob_key)이고 READ_RAW로만 연다. 여러 이슈의 관계는 issue_links.
--
-- 데이터 이관 규칙
--   1. Case가 있는 Voice: 이슈 id = Case id. 가장 먼저 접수된 Voice의 접수 정보를 이슈에 합친다.
--   2. 한 Case에 Voice가 여러 건이면 나머지 Voice는 각자 이슈(id = Voice id)가 되고 CLOSED·DUPLICATE로 닫히며
--      대표 이슈로 DUPLICATE_OF 연결을 남긴다.
--   3. Case가 없는 Voice: 이슈 id = Voice id. 분류 상태를 이슈 상태로 옮긴다(DUPLICATE는 CLOSED·DUPLICATE).
--   4. 합쳐진 Voice의 보호 자원 행·정책·Case → Voice 의존은 지운다. 감사 기록은 바꾸지 않고
--      issue_id_map에 이전 Voice id → 이슈 id 대응을 남긴다.
-- 업무 규칙(상태 전이, 중복 종결의 연결 필수, 연결 가시성, 권한 재계산)은 Core IssueService가 맡는다(ADR14).

-- ===========================================================================
-- 0. 보호 자원 종류 ISSUE 허용
-- ===========================================================================
ALTER TABLE iam.secured_resources DROP CONSTRAINT secured_resources_resource_type_check;
ALTER TABLE iam.secured_resources ADD CONSTRAINT secured_resources_resource_type_check CHECK (resource_type IN
  ('ORGANIZATION','CUSTOMER','PROJECT','CONTAINER','DOCUMENT','VOICE','CASE','ISSUE','KNOWLEDGE_VERSION','POLICY_ADMIN',
   'INGESTION_CONNECTOR','FOLDER'));
ALTER TABLE iam.policy_templates DROP CONSTRAINT policy_templates_resource_type_check;
ALTER TABLE iam.policy_templates ADD CONSTRAINT policy_templates_resource_type_check
  CHECK (resource_type IN ('DOCUMENT','VOICE','CASE','ISSUE','KNOWLEDGE_VERSION','FOLDER'));

-- ===========================================================================
-- 1. 테이블·컬럼 이름 변경 (FK·색인은 그대로 따라간다)
-- ===========================================================================
ALTER TABLE casework.cases RENAME TO issues;
ALTER TABLE casework.case_state_transitions RENAME TO issue_state_transitions;
ALTER TABLE casework.case_assignments RENAME TO issue_assignments;
ALTER TABLE casework.case_department_tasks RENAME TO issue_department_tasks;
ALTER TABLE casework.case_department_task_transitions RENAME TO issue_department_task_transitions;
ALTER TABLE casework.case_references RENAME TO issue_references;
ALTER TABLE casework.knowledge_candidate_cases RENAME TO knowledge_candidate_issues;
ALTER TABLE knowledge.case_draft_origins RENAME TO issue_draft_origins;

ALTER TABLE casework.issue_state_transitions RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.issue_assignments RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.issue_department_tasks RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.issue_references RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.knowledge_candidate_issues RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.knowledge_candidates RENAME COLUMN promoted_case_id TO promoted_issue_id;
ALTER TABLE casework.opinions RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.human_decisions RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.decision_opinions RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.actions RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.outcomes RENAME COLUMN case_id TO issue_id;
ALTER TABLE casework.ai_analyses RENAME COLUMN case_id TO issue_id;
ALTER TABLE knowledge.issue_draft_origins RENAME COLUMN case_id TO issue_id;
ALTER TABLE knowledge.approval_lines RENAME COLUMN case_id TO issue_id;
ALTER TABLE knowledge.knowledge_sources RENAME COLUMN case_id TO issue_id;
ALTER TABLE knowledge.knowledge_reuse RENAME COLUMN target_case_id TO target_issue_id;
ALTER TABLE intake.data_provenance RENAME COLUMN case_id TO issue_id;
ALTER TABLE ops.artifacts RENAME COLUMN case_id TO issue_id;
ALTER TABLE ops.feedback RENAME COLUMN case_id TO issue_id;
ALTER TABLE ops.rag_requests RENAME COLUMN case_id TO issue_id;

-- ===========================================================================
-- 2. 이슈에 접수 정보 컬럼 추가
-- ===========================================================================
ALTER TABLE casework.issues
  ADD COLUMN issue_no               bigint GENERATED ALWAYS AS IDENTITY,  -- 화면 번호 VOC-0241
  ADD COLUMN kind                   text,
  ADD COLUMN channel                text,
  ADD COLUMN connector_id           uuid,
  ADD COLUMN external_id            text,
  ADD COLUMN dedup_key              bytea,
  ADD COLUMN dataset_id             uuid REFERENCES intake.source_datasets(id),
  ADD COLUMN customer_id            uuid REFERENCES iam.customers(id),
  ADD COLUMN received_department_id uuid,
  ADD COLUMN received_at            timestamptz,
  ADD COLUMN urgency_hint           text,
  ADD COLUMN raw_classification     smallint CHECK (raw_classification BETWEEN 0 AND 3),
  ADD COLUMN raw_blob_key           text REFERENCES intake.blobs(blob_key),  -- 원문 영역. READ_RAW로만 연다
  ADD COLUMN clean_text             text,
  ADD COLUMN clean_title            text,
  ADD COLUMN pii_status             text,
  ADD COLUMN cleaning_config        text,
  ADD COLUMN triaged_by             uuid REFERENCES iam.users(id),
  ADD COLUMN triaged_at             timestamptz,
  ADD COLUMN created_by             uuid REFERENCES iam.users(id);

ALTER TABLE casework.issues ALTER COLUMN handler_id DROP NOT NULL;
ALTER TABLE casework.issues ALTER COLUMN department_id DROP NOT NULL;
ALTER TABLE casework.issues ALTER COLUMN state DROP DEFAULT;
ALTER TABLE casework.issues DROP CONSTRAINT cases_state_check;
ALTER TABLE casework.issues DROP CONSTRAINT cases_resource_type_check;
ALTER TABLE casework.issues DROP CONSTRAINT cases_id_resource_type_fkey;
ALTER TABLE casework.issues ALTER COLUMN resource_type DROP DEFAULT;

ALTER TABLE casework.ai_analyses DROP CONSTRAINT ai_analyses_check;
ALTER TABLE casework.ai_analyses DISABLE TRIGGER ai_analyses_append_only;

-- ===========================================================================
-- 3. 데이터 이관
-- ===========================================================================
CREATE TABLE casework.issue_id_map (
  voice_id   uuid PRIMARY KEY,
  issue_id   uuid NOT NULL,
  merged     boolean NOT NULL,         -- true = 대표 이슈에 합쳐짐(Voice 자원 삭제), false = Voice id가 그대로 이슈 id
  mapped_at  timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE casework.issue_id_map IS 'V29 이관 기록. 감사 기록의 이전 Voice id를 이슈 id로 찾을 때 쓴다. 변경 금지';

-- 3-1. Case마다 대표 Voice(가장 먼저 접수) 하나, 나머지는 중복 이슈
INSERT INTO casework.issue_id_map (voice_id, issue_id, merged)
SELECT voice_id, case_id, rn = 1 FROM (
  SELECT cv.voice_id, cv.case_id,
         row_number() OVER (PARTITION BY cv.case_id ORDER BY v.received_at, v.id) AS rn,
         row_number() OVER (PARTITION BY cv.voice_id ORDER BY cv.linked_at, cv.case_id) AS vn
    FROM casework.case_voices cv JOIN intake.voices v ON v.id = cv.voice_id
) x WHERE vn = 1 AND rn = 1;
INSERT INTO casework.issue_id_map (voice_id, issue_id, merged)
SELECT v.id, v.id, false FROM intake.voices v
 WHERE NOT EXISTS (SELECT 1 FROM casework.issue_id_map m WHERE m.voice_id = v.id);

-- 3-2. 대표 Voice의 접수 정보를 Case 이슈에 합침
UPDATE casework.issues i SET
  kind = v.kind, channel = v.channel, connector_id = v.connector_id, external_id = v.external_id,
  dedup_key = v.dedup_key, dataset_id = v.dataset_id, customer_id = v.customer_id,
  received_department_id = v.received_department_id, received_at = v.received_at, urgency_hint = v.urgency_hint,
  raw_classification = v.raw_classification, raw_blob_key = v.raw_blob_key, clean_text = v.clean_text,
  clean_title = v.clean_title, pii_status = v.pii_status, cleaning_config = v.cleaning_config,
  triaged_by = v.triaged_by, triaged_at = v.triaged_at, created_by = v.created_by,
  product_code = coalesce(i.product_code, v.product_code),
  created_at = least(i.created_at, v.created_at), resource_type = 'ISSUE'
  FROM casework.issue_id_map m JOIN intake.voices v ON v.id = m.voice_id
 WHERE m.merged AND i.id = m.issue_id;

-- 3-3. Case 없는 Voice와 중복으로 남는 Voice는 각자 이슈
INSERT INTO casework.issues (id, resource_type, organization_id, title, state, closed_reason, type_final, urgency_final,
    triage_override_reason, product_code, created_at, row_version, kind, channel, connector_id, external_id, dedup_key,
    dataset_id, customer_id, received_department_id, received_at, urgency_hint, raw_classification, raw_blob_key,
    clean_text, clean_title, pii_status, cleaning_config, triaged_by, triaged_at, created_by)
SELECT v.id, 'ISSUE', v.organization_id, coalesce(v.clean_title, v.title, '제목 없음'),
       CASE WHEN dup.case_id IS NOT NULL OR v.triage_status IN ('DUPLICATE','TRIAGED') THEN 'CLOSED'
            ELSE coalesce(v.triage_status, 'RECEIVED') END,
       CASE WHEN dup.case_id IS NOT NULL OR v.triage_status IN ('DUPLICATE','TRIAGED') THEN 'DUPLICATE' END,
       v.triage_type, v.triage_urgency, v.triage_override_reason, v.product_code, v.created_at, v.row_version,
       v.kind, v.channel, v.connector_id, v.external_id, v.dedup_key, v.dataset_id, v.customer_id,
       v.received_department_id, v.received_at, v.urgency_hint, v.raw_classification, v.raw_blob_key, v.clean_text,
       v.clean_title, v.pii_status, v.cleaning_config, v.triaged_by, v.triaged_at, v.created_by
  FROM intake.voices v
  JOIN casework.issue_id_map m ON m.voice_id = v.id AND NOT m.merged
  LEFT JOIN LATERAL (SELECT cv.case_id FROM casework.case_voices cv WHERE cv.voice_id = v.id
                      ORDER BY cv.linked_at LIMIT 1) dup ON true;

-- 3-4. 이슈 연결 테이블과 중복 연결
CREATE TABLE casework.issue_links (
  id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id  uuid NOT NULL REFERENCES iam.organizations(id),
  from_issue_id    uuid NOT NULL,
  to_issue_id      uuid NOT NULL,
  link_type        text NOT NULL CHECK (link_type IN ('DUPLICATE_OF','RELATES_TO','BLOCKS','CAUSED_BY')),
  note             text CHECK (note IS NULL OR length(btrim(note)) > 0),
  created_by       uuid NOT NULL,
  created_at       timestamptz NOT NULL DEFAULT now(),
  removed_by       uuid,
  removed_at       timestamptz,
  removed_reason   text,
  FOREIGN KEY (from_issue_id, organization_id) REFERENCES casework.issues(id, organization_id),
  FOREIGN KEY (to_issue_id, organization_id)   REFERENCES casework.issues(id, organization_id),
  FOREIGN KEY (created_by, organization_id)    REFERENCES iam.users(id, organization_id),
  FOREIGN KEY (removed_by, organization_id)    REFERENCES iam.users(id, organization_id),
  CONSTRAINT issue_links_not_self_chk CHECK (from_issue_id <> to_issue_id),
  CONSTRAINT issue_links_removed_chk CHECK (
    (removed_at IS NULL) = (removed_by IS NULL) AND (removed_at IS NULL) = (removed_reason IS NULL))
);
-- 같은 방향·종류의 살아 있는 연결은 하나, 한 이슈의 살아 있는 중복 대상은 하나
CREATE UNIQUE INDEX issue_links_active_uq ON casework.issue_links (from_issue_id, to_issue_id, link_type)
  WHERE removed_at IS NULL;
CREATE UNIQUE INDEX issue_links_one_duplicate_uq ON casework.issue_links (from_issue_id)
  WHERE removed_at IS NULL AND link_type = 'DUPLICATE_OF';
CREATE INDEX issue_links_to_idx ON casework.issue_links (to_issue_id) WHERE removed_at IS NULL;
COMMENT ON TABLE casework.issue_links IS
  '이슈 연결(중복·관련·선행·원인). 양쪽 이슈를 모두 READ할 수 있는 사람에게만 보인다. 해제는 표시만, 삭제 금지 → Core IssueService (CR94)';

INSERT INTO casework.issue_links (organization_id, from_issue_id, to_issue_id, link_type, note, created_by, created_at)
SELECT i.organization_id, m.issue_id, cv.case_id, 'DUPLICATE_OF', 'V29 이관: 같은 Case에 연결되어 있던 VOC',
       cv.linked_by, cv.linked_at
  FROM casework.issue_id_map m
  JOIN casework.case_voices cv ON cv.voice_id = m.voice_id
  JOIN casework.issues i ON i.id = m.issue_id
 WHERE NOT m.merged
   AND cv.linked_at = (SELECT min(c2.linked_at) FROM casework.case_voices c2 WHERE c2.voice_id = m.voice_id);

-- 3-5. Voice를 가리키던 행을 이슈로
UPDATE casework.ai_analyses a SET issue_id = m.issue_id
  FROM casework.issue_id_map m WHERE a.voice_id = m.voice_id;
UPDATE ingestion.ingestion_steps s SET voice_id = m.issue_id
  FROM casework.issue_id_map m WHERE s.voice_id = m.voice_id AND m.merged;
UPDATE intake.data_provenance p SET issue_id = m.issue_id, voice_id = NULL
  FROM casework.issue_id_map m WHERE p.voice_id = m.voice_id;
UPDATE casework.outcome_evidence e SET voice_id = m.issue_id
  FROM casework.issue_id_map m WHERE e.voice_id = m.voice_id AND m.merged;
UPDATE ops.artifacts a SET voice_id = m.issue_id
  FROM casework.issue_id_map m WHERE a.voice_id = m.voice_id AND m.merged;
UPDATE ops.outbox o SET aggregate_type = 'ISSUE', aggregate_id = m.issue_id
  FROM casework.issue_id_map m WHERE o.aggregate_type = 'VOICE' AND o.aggregate_id = m.voice_id;
UPDATE ops.outbox SET aggregate_type = 'ISSUE' WHERE aggregate_type = 'CASE';

-- 3-6. Voice FK를 이슈 FK로 바꿈
ALTER TABLE casework.ai_analyses DROP COLUMN voice_id;
ALTER TABLE casework.ai_analyses ALTER COLUMN issue_id SET NOT NULL;
ALTER TABLE casework.ai_analyses ENABLE TRIGGER ai_analyses_append_only;
ALTER TABLE ingestion.ingestion_steps DROP CONSTRAINT ingestion_steps_voice_id_fkey;
ALTER TABLE ingestion.ingestion_steps RENAME COLUMN voice_id TO issue_id;
ALTER TABLE ingestion.ingestion_steps ADD CONSTRAINT ingestion_steps_issue_fk
  FOREIGN KEY (issue_id) REFERENCES casework.issues(id);
ALTER TABLE casework.outcome_evidence DROP CONSTRAINT outcome_evidence_voice_id_fkey;
ALTER TABLE casework.outcome_evidence RENAME COLUMN voice_id TO issue_id;
ALTER TABLE casework.outcome_evidence ADD CONSTRAINT outcome_evidence_issue_fk
  FOREIGN KEY (issue_id) REFERENCES casework.issues(id);
ALTER TABLE intake.data_provenance DROP CONSTRAINT data_provenance_check;
ALTER TABLE intake.data_provenance DROP COLUMN voice_id;
ALTER TABLE intake.data_provenance ADD CONSTRAINT data_provenance_check
  CHECK (num_nonnulls(document_version_id, knowledge_version_id, issue_id) = 1);
ALTER TABLE ops.artifacts DROP CONSTRAINT artifacts_check;
ALTER TABLE ops.artifacts DROP CONSTRAINT artifacts_check2;
ALTER TABLE ops.artifacts DROP CONSTRAINT artifacts_check7;
ALTER TABLE ops.artifacts DROP CONSTRAINT artifacts_kind_check;
ALTER TABLE ops.artifacts DROP CONSTRAINT artifacts_kind_voice_id_document_version_id_case_id_outcome_key;
UPDATE ops.artifacts SET issue_id = voice_id WHERE voice_id IS NOT NULL;
ALTER TABLE ops.artifacts DROP COLUMN voice_id;
UPDATE ops.artifacts SET kind = CASE kind WHEN 'RAW_VOICE' THEN 'RAW_ISSUE' WHEN 'CLEAN_VOICE' THEN 'CLEAN_ISSUE'
                                      WHEN 'CASE' THEN 'ISSUE' ELSE kind END;
ALTER TABLE ops.artifacts
  ADD CONSTRAINT artifacts_kind_check CHECK (kind IN ('RAW_ISSUE','CLEAN_ISSUE','ISSUE','DOCUMENT_VERSION','OUTCOME',
                                                      'KNOWLEDGE_VERSION','INDEX_REVISION','DISTRIBUTION')),
  ADD CONSTRAINT artifacts_issue_chk CHECK ((kind IN ('RAW_ISSUE','CLEAN_ISSUE','ISSUE')) = (issue_id IS NOT NULL)),
  ADD CONSTRAINT artifacts_one_target_chk CHECK (num_nonnulls(document_version_id, issue_id, outcome_id,
                                                              knowledge_version_id, index_revision_id, distribution_id) = 1),
  ADD CONSTRAINT artifacts_target_uq UNIQUE NULLS NOT DISTINCT (kind, document_version_id, issue_id, outcome_id,
                                                                knowledge_version_id, index_revision_id, distribution_id, revision);
-- 관계 규칙은 변경 금지 테이블이라 새 종류 이름의 규칙을 더한다(이전 이름 행은 이력으로 남음)
INSERT INTO ops.artifact_relation_rules (relation_type, from_kind, to_kind)
SELECT relation_type,
       CASE from_kind WHEN 'RAW_VOICE' THEN 'RAW_ISSUE' WHEN 'CLEAN_VOICE' THEN 'CLEAN_ISSUE' WHEN 'CASE' THEN 'ISSUE' ELSE from_kind END,
       CASE to_kind   WHEN 'RAW_VOICE' THEN 'RAW_ISSUE' WHEN 'CLEAN_VOICE' THEN 'CLEAN_ISSUE' WHEN 'CASE' THEN 'ISSUE' ELSE to_kind END
  FROM ops.artifact_relation_rules
 WHERE from_kind IN ('RAW_VOICE','CLEAN_VOICE','CASE') OR to_kind IN ('RAW_VOICE','CLEAN_VOICE','CASE')
ON CONFLICT DO NOTHING;
ALTER TABLE ops.pipeline_runs DROP CONSTRAINT pipeline_runs_source_kind_check;
UPDATE ops.pipeline_runs SET source_kind = 'ISSUE' WHERE source_kind = 'VOICE';
ALTER TABLE ops.pipeline_runs ADD CONSTRAINT pipeline_runs_source_kind_check
  CHECK (source_kind IN ('DOCUMENT_VERSION','ISSUE','KNOWLEDGE_VERSION'));

-- 3-7. 합쳐진 Voice의 보호 자원 정리, 나머지 Voice·Case 자원은 ISSUE로
DELETE FROM iam.resource_dependencies d USING casework.issue_id_map m
 WHERE d.depends_on_resource_id = m.voice_id;
DELETE FROM iam.no_reader_alerts n USING casework.issue_id_map m WHERE n.resource_id = m.voice_id AND m.merged;
DELETE FROM iam.emergency_access_grants g USING casework.issue_id_map m WHERE g.resource_id = m.voice_id AND m.merged;
DELETE FROM iam.succession_items s USING casework.issue_id_map m WHERE s.resource_id = m.voice_id AND m.merged;
DELETE FROM iam.resource_policies p USING casework.issue_id_map m WHERE p.resource_id = m.voice_id AND m.merged;
DROP TABLE casework.case_voices;
DROP TABLE intake.voices;
DELETE FROM iam.secured_resources r USING casework.issue_id_map m WHERE r.id = m.voice_id AND m.merged;
UPDATE iam.secured_resources SET resource_type = 'ISSUE' WHERE resource_type IN ('VOICE','CASE');

-- 3-8. 권한 템플릿: Case 템플릿을 ISSUE로, Voice 템플릿 항목은 같은 키의 ISSUE 템플릿에 합침
INSERT INTO iam.policy_template_entries (template_id, subject_kind, principal_id, include_descendants, action, effect)
SELECT c.id, e.subject_kind, e.principal_id, e.include_descendants, e.action, e.effect
  FROM iam.policy_templates v
  JOIN iam.policy_templates c ON c.organization_id = v.organization_id
       AND c.department_id IS NOT DISTINCT FROM v.department_id AND c.classification_level = v.classification_level
       AND c.resource_type = 'CASE' AND c.status = 'ACTIVE'
  JOIN iam.policy_template_entries e ON e.template_id = v.id
 WHERE v.resource_type = 'VOICE' AND v.status = 'ACTIVE'
ON CONFLICT DO NOTHING;
UPDATE iam.policy_templates v SET status = 'RETIRED'
 WHERE v.resource_type = 'VOICE' AND v.status = 'ACTIVE' AND EXISTS (
   SELECT 1 FROM iam.policy_templates c WHERE c.organization_id = v.organization_id
      AND c.department_id IS NOT DISTINCT FROM v.department_id AND c.classification_level = v.classification_level
      AND c.resource_type = 'CASE' AND c.status = 'ACTIVE');
UPDATE iam.policy_templates SET resource_type = 'ISSUE' WHERE resource_type IN ('VOICE','CASE') AND status <> 'RETIRED';

ALTER TABLE iam.secured_resources DROP CONSTRAINT secured_resources_resource_type_check;
ALTER TABLE iam.secured_resources ADD CONSTRAINT secured_resources_resource_type_check CHECK (resource_type IN
  ('ORGANIZATION','CUSTOMER','PROJECT','CONTAINER','DOCUMENT','ISSUE','KNOWLEDGE_VERSION','POLICY_ADMIN',
   'INGESTION_CONNECTOR','FOLDER'));
ALTER TABLE iam.policy_templates DROP CONSTRAINT policy_templates_resource_type_check;
ALTER TABLE iam.policy_templates ADD CONSTRAINT policy_templates_resource_type_check
  CHECK (resource_type IN ('DOCUMENT','VOICE','CASE','ISSUE','KNOWLEDGE_VERSION','FOLDER'));  -- VOICE·CASE는 RETIRED 이력만

-- ===========================================================================
-- 4. 이슈 제약
-- ===========================================================================
UPDATE casework.issues SET resource_type = 'ISSUE' WHERE resource_type <> 'ISSUE';
ALTER TABLE casework.issues
  ALTER COLUMN resource_type SET DEFAULT 'ISSUE',
  ALTER COLUMN state SET DEFAULT 'RECEIVED',
  ADD CONSTRAINT issues_resource_type_check CHECK (resource_type = 'ISSUE'),
  ADD CONSTRAINT issues_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type),
  ADD CONSTRAINT issues_state_check CHECK (state IN
    ('RECEIVED','CLEANING','QUARANTINED','ANALYZED','ANALYSIS_FAILED',
     'OPEN','COLLECTING_OPINIONS','DECIDED','IN_ACTION','CLOSED')),
  ADD CONSTRAINT issues_issue_no_uq UNIQUE (issue_no),
  ADD CONSTRAINT issues_kind_check CHECK (kind IS NULL OR kind IN ('EXTERNAL_VOC','INTERNAL_PROPOSAL')),
  ADD CONSTRAINT issues_pii_status_check CHECK (pii_status IS NULL OR pii_status IN ('PENDING','CLEANED','REVIEW_REQUIRED','FAILED')),
  ADD CONSTRAINT issues_connector_fk FOREIGN KEY (connector_id, organization_id)
    REFERENCES ingestion.ingestion_connectors(id, organization_id),
  ADD CONSTRAINT issues_received_department_fk FOREIGN KEY (received_department_id, organization_id)
    REFERENCES iam.departments(id, organization_id),
  ADD CONSTRAINT issues_title_nonblank_chk CHECK (length(btrim(title)) > 0),
  ADD CONSTRAINT issues_urgency_hint_nonblank_chk CHECK (urgency_hint IS NULL OR length(btrim(urgency_hint)) > 0),
  -- 정제문은 정제 완료일 때만
  ADD CONSTRAINT issues_clean_text_chk CHECK ((pii_status = 'CLEANED') = (clean_text IS NOT NULL)),
  -- 분석·분류·처리 단계는 정제 완료 이슈만. 원문 없는 이슈는 이관 전 Case뿐이다
  ADD CONSTRAINT issues_requires_clean_chk CHECK (
    state IN ('RECEIVED','CLEANING','QUARANTINED') OR pii_status IS NULL OR pii_status = 'CLEANED'),
  ADD CONSTRAINT issues_quarantine_pii_chk CHECK (state <> 'QUARANTINED' OR pii_status IN ('REVIEW_REQUIRED','FAILED')),
  -- 분류 확정 뒤(처리 단계)에는 메인 부서·담당자 필수, 분류 전에는 비움
  ADD CONSTRAINT issues_triage_owner_chk CHECK (
    (state IN ('OPEN','COLLECTING_OPINIONS','DECIDED','IN_ACTION'))
      <= (department_id IS NOT NULL AND handler_id IS NOT NULL)),
  ADD CONSTRAINT issues_pre_triage_owner_chk CHECK (
    state NOT IN ('RECEIVED','CLEANING','QUARANTINED','ANALYZED','ANALYSIS_FAILED')
      OR (department_id IS NULL AND handler_id IS NULL)),
  ADD CONSTRAINT issues_triaged_chk CHECK ((triaged_at IS NULL) = (triaged_by IS NULL)),
  -- 새 이슈는 접수 부서·접수 시각·채널 필수(이관 전 Case에는 없을 수 있어 NOT VALID)
  ADD CONSTRAINT issues_intake_required_chk CHECK (
    received_department_id IS NOT NULL AND received_at IS NOT NULL AND channel IS NOT NULL
    AND kind IS NOT NULL AND dedup_key IS NOT NULL AND raw_blob_key IS NOT NULL AND pii_status IS NOT NULL
    AND created_by IS NOT NULL) NOT VALID;
CREATE UNIQUE INDEX issues_channel_external_uq ON casework.issues (channel, external_id) WHERE external_id IS NOT NULL;
CREATE INDEX issues_dedup_idx ON casework.issues (dedup_key);
CREATE INDEX issues_received_department_idx ON casework.issues (received_department_id, received_at DESC);
CREATE INDEX issues_triage_queue_idx ON casework.issues (state, received_at)
  WHERE state IN ('ANALYZED','ANALYSIS_FAILED','QUARANTINED');
CREATE INDEX issues_connector_idx ON casework.issues (connector_id) WHERE connector_id IS NOT NULL;

COMMENT ON TABLE casework.issues IS
  'VOC 이슈. 접수 한 건 = 이슈 한 건(ADR18). 원문(raw_blob_key)은 READ_RAW, 정제문은 READ. 상태: 접수·정제·격리·분석 → 분류 확정(OPEN) → 처리 → CLOSED. '
  '상태 전이·분류 확정·중복 종결·권한 재계산 → Core IssueService (CR92~CR96)';

GRANT SELECT, INSERT, UPDATE ON casework.issue_links TO ekl_app;
GRANT SELECT ON casework.issue_id_map TO ekl_app;
