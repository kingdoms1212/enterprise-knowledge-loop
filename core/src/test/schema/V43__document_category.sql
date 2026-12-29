-- V43: 문서 성격(카테고리) — AI 제안과 사람 확정 (2026-12-30, S082)
-- 문서 버전을 올려 파싱이 끝나면 로컬 LLM이 성격을 제안한다(버전마다 한 번, 제안은 따로 저장).
-- 문서의 성격은 사람이 확정한 값만 documents에 둔다. 제안이 확정값을 덮어쓰지 않는다.
-- 제안과 다르게 확정하면 사유를 남긴다(사유가 필요한지는 Core가 판단하고, DB는 값의 모양만 지킨다).
-- 선언형 제약만 둔다.

CREATE TABLE intake.document_category_suggestions (
  document_version_id uuid PRIMARY KEY,
  document_id         uuid NOT NULL,
  category            text NOT NULL
    CHECK (category IN ('POLICY', 'PROCEDURE', 'INCIDENT', 'TECHNICAL', 'NOTICE', 'OTHER')),
  reason              text CHECK (reason IS NULL OR length(reason) <= 200),
  flags               text[] NOT NULL DEFAULT '{}'
    CHECK (flags <@ ARRAY['INJECTION_SUSPECTED', 'OUTPUT_BLOCKED']::text[]),
  mode                text NOT NULL CHECK (mode IN ('DUMMY', 'MODEL')),
  model               text,
  prompt_version_id   text NOT NULL CHECK (length(prompt_version_id) BETWEEN 1 AND 100),
  created_at          timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY (document_version_id, document_id) REFERENCES intake.document_versions(id, document_id)
);

COMMENT ON TABLE intake.document_category_suggestions IS
  '문서 버전마다 AI가 낸 성격 제안 하나. 확정값이 아니며 확정은 intake.documents.category';

ALTER TABLE intake.documents
  ADD COLUMN category text
    CHECK (category IN ('POLICY', 'PROCEDURE', 'INCIDENT', 'TECHNICAL', 'NOTICE', 'OTHER')),
  ADD COLUMN category_decided_by uuid REFERENCES iam.users(id),
  ADD COLUMN category_decided_at timestamptz,
  ADD COLUMN category_override_reason text CHECK (length(btrim(category_override_reason)) BETWEEN 1 AND 500),
  ADD CONSTRAINT documents_category_decision_chk CHECK (
    (category IS NULL AND category_decided_by IS NULL AND category_decided_at IS NULL
       AND category_override_reason IS NULL)
    OR (category IS NOT NULL AND category_decided_by IS NOT NULL AND category_decided_at IS NOT NULL));

COMMENT ON COLUMN intake.documents.category IS '사람이 확정한 문서 성격. AI 제안은 intake.document_category_suggestions';
COMMENT ON COLUMN intake.documents.category_override_reason IS 'AI 제안과 다르게 확정했을 때의 사유';

GRANT SELECT, INSERT ON intake.document_category_suggestions TO ekl_app;
