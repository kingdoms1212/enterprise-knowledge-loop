// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
package com.ekl.core.retrieval.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.PipelineManagement;

public interface PipelineManagementDao {
    Optional<UUID> active(UUID organization);
    List<PipelineManagement.Version> versions();
    List<PipelineManagement.Run> runs(UUID organization);
    List<PipelineManagement.History> history(UUID organization);
    boolean hasGate(UUID organization, UUID version, UUID run);
    boolean wasActivated(UUID organization, UUID version);
    UUID switchTo(SessionContext session, UUID version, UUID previous, UUID run, String reason);
    void enqueueReindex(SessionContext session);
    /** Index jobs that build revisions with a candidate pipeline next to the active index (never published). */
    void enqueueCandidateIndex(SessionContext session, UUID version);
    /** Makes ready revisions of the now active pipeline the active index of every resource they still match. */
    void adoptPipelineIndex(UUID organization, UUID version);
    // [S071] 2026-12-28 분류 프롬프트 활성화·롤백
    Optional<String> activeTriagePrompt(UUID organization);
    List<PipelineManagement.TriageHistory> triageHistory(UUID organization);
    boolean hasTriageGate(UUID organization, String prompt, UUID run);
    boolean wasTriageActivated(UUID organization, String prompt);
    UUID switchTriage(SessionContext session, String prompt, String previous, UUID run, String reason);
    List<PipelineManagement.TriageDepartment> triageDepartments(UUID organization);
    /** Sets what an active department of the organization does; false when there is no such department. */
    boolean setDuty(UUID organization, UUID department, String duty);
}
