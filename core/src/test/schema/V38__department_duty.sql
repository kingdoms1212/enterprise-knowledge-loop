-- V38: 부서마다 하는 일 설명 (2026-12-28, 기획서 R05·R41, review/retrospective/2026-12-28-voc-triage-llm.md)
-- VOC 분류 제안(프롬프트 voc-triage-v3)이 부서 이름만으로는 맡을 부서를 잘 못 고른다(보류 세트 부서 정확도 0.65).
-- 조직이 부서마다 하는 일을 한두 문장으로 적어 두면 Core가 분류 후보와 함께 모델에 보낸다. 비워 두면 이름만 보낸다.
-- 선언형 제약(길이)만 둔다.
ALTER TABLE iam.departments
  ADD COLUMN duty text CHECK (duty IS NULL OR char_length(btrim(duty)) BETWEEN 1 AND 300);
COMMENT ON COLUMN iam.departments.duty IS '부서가 하는 일(분류 제안 후보 설명). 300자 이내, 비우면 이름만 쓴다';
