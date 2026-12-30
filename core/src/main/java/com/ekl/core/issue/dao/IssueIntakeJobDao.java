// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 작업을 임대로 잡고(모델을 기다리는 동안 잠금 없이) LLM 분류 제안·후보·결과 저장
package com.ekl.core.issue.dao;

import com.ekl.core.issue.IssueIntakeJobReference;
import com.ekl.core.issue.IssueIntakeJobDepartment;
import com.ekl.core.issue.IssueIntakeJobAnalysis;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.ekl.common.support.OutboxLease;

public interface IssueIntakeJobDao {
    /** A claimed intake job. attempts counts this claim. */

    /** Appends a KNOWLEDGE_DRAFT result (the AI original or the failure) and returns its id. */
    UUID knowledgeDraftAnalysis(UUID issue, UUID request, String status, String outputJson, String model, String prompt, String error);


    Optional<String> activeTriagePrompt(UUID organization);
    List<IssueIntakeJobDepartment> departments(UUID organization, int limit);
    List<IssueIntakeJobReference> referenceCandidates(UUID organization, List<String> terms, int limit);
    void analysis(OutboxLease event, IssueIntakeJobAnalysis analysis);
}
