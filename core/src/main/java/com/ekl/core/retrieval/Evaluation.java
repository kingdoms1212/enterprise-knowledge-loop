// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
package com.ekl.core.retrieval;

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
                            @JsonProperty("expected_status") String expectedStatus) {
    }

    public record RunInput(@JsonProperty("eval_set_id") UUID evalSet) {
    }

    /** One stored item as the runner uses it. */
    public record Item(UUID id, String group, String question, UUID subject, List<UUID> expected, List<UUID> forbidden) {
    }

    public record SetSummary(UUID id, String task, String split, int version, int items) {
    }

    /** How much of the published content a pipeline version has indexed (keyword and vector). */
    public record Coverage(UUID pipeline, int total, int keywordReady, int vectorReady) {
    }

    public record RunResult(UUID id, String verdict, int leaks, boolean securityPassed, String metrics) {
    }
}
