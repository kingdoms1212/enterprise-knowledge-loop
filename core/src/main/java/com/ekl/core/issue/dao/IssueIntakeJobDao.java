// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 작업을 임대로 잡고(모델을 기다리는 동안 잠금 없이) LLM 분류 제안·후보·결과 저장
package com.ekl.core.issue.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IssueIntakeJobDao {
    /** A claimed intake job. attempts counts this claim. */
    record Event(UUID id, UUID voice, UUID lease, int attempts, int maxAttempts) {}
    record Input(UUID organization, String title, String blob, byte[] hash, UUID department, String urgency) {}
    record Department(UUID id, String name, String duty) {}
    record Reference(UUID id, String title) {}
    /** One suggestion row of casework.ai_analyses (task CLASSIFY). */
    record Analysis(String status, String outputJson, String promptVersion, String model, String referencesJson,
                    String errorCode) {}

    Optional<Event> claim();
    boolean lockLease(Event event);
    Optional<Input> lockInput(Event event);
    /** Locks the issue while its suggestion is written; empty when it left the intake states meanwhile. */
    boolean lockForSuggestion(Event event);
    void cleaned(Event event, String title, String text);
    Optional<String> activeTriagePrompt(UUID organization);
    List<Department> departments(UUID organization, int limit);
    List<Reference> referenceCandidates(UUID organization, List<String> terms, int limit);
    void analysis(Event event, Analysis analysis);
    void analyzed(Event event, String state);
    void quarantine(Event event, String piiStatus);
    void finish(Event event, String status, String error);
    void retryLater(Event event, String error);
}
