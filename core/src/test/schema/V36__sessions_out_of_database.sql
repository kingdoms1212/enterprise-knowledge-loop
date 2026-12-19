-- V36: 세션을 DB에서 뺀다 (2026-12-20, review/retrospective/2026-12-20-session-store-problems.md)
-- 세션과 세션 문맥(조직·재직·발령)은 Redis(Spring Session Data Redis)에 둔다.
-- 요청마다 DB 왕복(접근 시각 쓰기 포함)을 없애고, DB가 유출돼도 세션 번호가 나가지 않게 한다.
-- 남아 있던 세션 행은 모두 지워지므로 전환 시 모든 사용자는 다시 로그인한다.
DROP TABLE IF EXISTS iam.session_contexts CASCADE;
DROP TABLE IF EXISTS iam.http_sessions_attributes CASCADE;
DROP TABLE IF EXISTS iam.http_sessions CASCADE;
