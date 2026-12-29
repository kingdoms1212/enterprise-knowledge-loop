-- V44: VOC 처리 도우미 도구에 관계 따라가기(follow_relation) 추가 (2026-12-30, S083)
-- 검색 결과 하나에서 지식그래프로 이어진 자료를 보는 도구. 실행은 Core가 담당자 본인 권한으로 한다.
-- 도구 이름 목록만 넓힌다. 선언형 제약만 둔다.

ALTER TABLE ops.assistant_steps DROP CONSTRAINT assistant_steps_tool_check;
ALTER TABLE ops.assistant_steps ADD CONSTRAINT assistant_steps_tool_check
  CHECK (tool IN ('search', 'similar_issues', 'open_issue', 'follow_relation'));
