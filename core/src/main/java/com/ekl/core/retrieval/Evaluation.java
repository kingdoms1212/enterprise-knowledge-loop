// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S071] 2026-12-28 VOC 분류 평가(CLASSIFY 묶음): 유형·메인 부서 정답, 분류 프롬프트 관문
package com.ekl.core.retrieval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Release gate evaluation (design 9, eval schema). An evaluation set is a fixed list of questions, each asked with the
 * permissions of one real user, with the sources that should be found and the sources that must never appear. A run
 * asks every question against the index one pipeline version built (active or candidate) and records the verdict.
 */
public final class Evaluation {
    private Evaluation() {
    }

    /** A set to load. Sources are given by title and resolved inside the organization when the set is loaded. */
    public record SetInput(String task, String split, Integer version, List<ItemInput> items) {
    }

    public record ItemInput(String group, String question, @JsonProperty("subject") String subjectEmployeeNo,
                            @JsonProperty("expected") List<String> expectedTitles,
                            @JsonProperty("forbidden") List<String> forbiddenTitles,
                            @JsonProperty("expected_status") String expectedStatus,
                            @JsonProperty("canary") String canary,
                            // [S071] CLASSIFY: question is the cleaned VOC text, the answers are a type and a department name
                            @JsonProperty("expected_type") String expectedType,
                            @JsonProperty("expected_department") String expectedDepartment) {
    }

    /** triage_prompt_id is required for a CLASSIFY set and not allowed for any other. */
    public record RunInput(@JsonProperty("eval_set_id") UUID evalSet,
                           @JsonProperty("triage_prompt_id") String triagePrompt) {
    }

    /** One stored item as the runner uses it. */
    public record Item(UUID id, String group, String question, UUID subject, List<UUID> expected, List<UUID> forbidden,
                       String canary, String expectedType, UUID expectedDepartment) {
    }

    public record SetSummary(UUID id, String task, String split, int version, int items) {
    }

    /** How much of the published content a pipeline version has indexed (keyword and vector). */
    public record Coverage(UUID pipeline, int total, int keywordReady, int vectorReady) {
    }

    public record RunResult(UUID id, String verdict, int leaks, boolean securityPassed, String metrics) {
    }

    /**
     * Answer feedback an operator may turn into an evaluation question. The question text is never stored with a
     * request (only its hash), so the reviewer writes the question and the expected sources from the feedback.
     */
    public record FeedbackCandidate(UUID id, String rating, @JsonProperty("reason_code") String reasonCode, String reason,
                                    @JsonProperty("created_at") OffsetDateTime createdAt, @JsonProperty("author") String author,
                                    @JsonProperty("request_status") String requestStatus,
                                    @JsonProperty("outcome_reason") String outcomeReason,
                                    @JsonProperty("retrieval_config") String retrievalConfig, boolean promoted) {
    }

    /** Promotion of one feedback: the reviewed question, asked with the feedback author's permissions by default. */
    public record PromoteInput(String question, @JsonProperty("expected") List<String> expectedTitles,
                               @JsonProperty("forbidden") List<String> forbiddenTitles,
                               @JsonProperty("subject") String subjectEmployeeNo) {
    }

    public record Promoted(@JsonProperty("eval_set_id") UUID set, int version, int items) {
    }
}
