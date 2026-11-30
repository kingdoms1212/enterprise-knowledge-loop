// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;
import com.ekl.common.auth.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;

public interface IssueKnowledgeDao {
    Optional<ClosedCase> lock(UUID organization, UUID id);
    Optional<NewKnowledge.Created> draft(UUID id);
    void register(UUID id, UUID version);
    void requested(UUID id, UUID actor);
    void requireApplicability(UUID outcome, String applicability);
    UUID outcome(ClosedCase source, String applicability);
    Optional<RequestedDraft> claimRequested();
    Optional<UUID> organization(UUID issueId);
    Optional<SessionContext> handlerSession(UUID organization, UUID department, UUID handler);
    void finishRequested(UUID event);
    void failRequested(UUID event, String code);

    record RequestedDraft(UUID event, UUID issueId) {}

    record ClosedCase(String title, UUID id, UUID handler, UUID department, Integer classification, long revision, String state,
                      String closeType, String note, UUID decision, UUID outcome, String result,
                      String summary, String applicability, String limitations) {}
}
