// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S073] 2026-12-28 AI 초안 원안: 작업 임대, 이슈 기록 자료, AI 결과 기록과 초안 출처
package com.ekl.core.knowledge.dao;

import com.ekl.core.knowledge.RequestedDraft;
import java.util.Optional;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;

public interface IssueKnowledgeDao {
    Optional<ClosedCase> lock(UUID organization, UUID id);
    Optional<NewKnowledge.Created> draft(UUID id);
    void register(UUID id, UUID version);
    /** The draft's origin: AI (from the model's original) or TEMPLATE, with the AI result it came from if any. */
    void register(UUID id, UUID version, String draftedBy, UUID analysis);
    void requested(UUID id, UUID actor);
    void requireApplicability(UUID outcome, String applicability);
    UUID outcome(ClosedCase source, String applicability);
    /** Takes the next requested draft for a while (RUNNING with a lease); an expired lease may be taken over. */
    Optional<RequestedDraft> claimRequested();
    /** Locks the job if this server still holds its lease. */
    boolean lockLease(RequestedDraft request);
    /** The cleaned VOC and the current decision of the issue, the material of the AI draft with the outcome. */
    Material material(UUID issue, UUID decision);
    /** Appends a KNOWLEDGE_DRAFT result (the AI original or the failure) and returns its id. */
    UUID analysis(UUID issue, UUID request, String status, String outputJson, String model, String prompt, String error);
    Optional<UUID> organization(UUID issueId);
    Optional<SessionContext> handlerSession(UUID organization, UUID department, UUID handler);
    void finishRequested(UUID event);
    void failRequested(UUID event, String code);

    record ClosedCase(String title, UUID id, UUID handler, UUID department, Integer classification, long revision, String state,
                      String closeType, String note, UUID decision, UUID outcome, String result,
                      String summary, String applicability, String limitations) {}

    record Material(String vocTitle, String voc, String decision, String reason) {}
}
