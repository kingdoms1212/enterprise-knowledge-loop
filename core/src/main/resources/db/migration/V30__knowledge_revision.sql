-- V30: knowledge revision drafts and improvement-feedback candidates (design 3.6 IMPROVEMENT_FEEDBACK, 6.3.1).
-- A published knowledge version can be revised into a new DRAFT version of the same knowledge. The new version keeps
-- its own resource policy and copies the sources of the version it revises. A knowledge candidate raised by repeated
-- "needs improvement" feedback is promoted to such a revision instead of an issue.

ALTER TABLE knowledge.knowledge_versions
  ADD COLUMN revised_from_id uuid REFERENCES knowledge.knowledge_versions(id);
COMMENT ON COLUMN knowledge.knowledge_versions.revised_from_id IS
  '개정 초안의 원본 버전. 원본 본문·근거를 복사해 시작하며, 게시되면 색인 작업이 활성 버전을 새 버전으로 바꾼다';

-- At most one open (DRAFT or REVIEW) version per knowledge, so a revision never races another revision.
CREATE UNIQUE INDEX knowledge_versions_one_open_uq ON knowledge.knowledge_versions (knowledge_id)
  WHERE state IN ('DRAFT', 'REVIEW');

ALTER TABLE casework.knowledge_candidates
  ADD COLUMN promoted_version_id uuid REFERENCES knowledge.knowledge_versions(id);

DO $$
DECLARE
  name text;
BEGIN
  SELECT c.conname INTO name
    FROM pg_constraint c
   WHERE c.conrelid = 'casework.knowledge_candidates'::regclass AND c.contype = 'c'
     AND pg_get_constraintdef(c.oid) LIKE '%promoted_issue_id%';
  IF name IS NOT NULL THEN
    EXECUTE format('ALTER TABLE casework.knowledge_candidates DROP CONSTRAINT %I', name);
  END IF;
END $$;

ALTER TABLE casework.knowledge_candidates
  ADD CONSTRAINT knowledge_candidates_promoted_target_chk
  CHECK (status <> 'PROMOTED' OR promoted_issue_id IS NOT NULL OR promoted_version_id IS NOT NULL),
  ADD CONSTRAINT knowledge_candidates_improvement_target_chk
  CHECK (signal <> 'IMPROVEMENT_FEEDBACK' OR promoted_issue_id IS NULL);
