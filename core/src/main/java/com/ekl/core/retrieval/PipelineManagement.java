// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S071] 2026-12-28 분류 프롬프트 활성화·롤백(평가 관문 R51)
package com.ekl.core.retrieval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class PipelineManagement {
    private PipelineManagement() {}

    public record Version(UUID id, String code, String backend) {}
    public record Run(UUID id, UUID pipeline, String task, String split, String verdict, Integer leaks,
                      Boolean securityPassed, OffsetDateTime finishedAt, String metrics, String criteria) {}
    public record History(UUID id, UUID version, UUID previous, String kind, UUID run, String reason, OffsetDateTime time) {}
    public record Overview(UUID active, List<Version> pipelines, List<Run> runs, List<History> history,
                           List<Evaluation.Coverage> coverage, List<Evaluation.SetSummary> sets,
                           List<Evaluation.FeedbackCandidate> feedback,
                           @JsonProperty("triage_prompt") String triagePrompt,
                           @JsonProperty("triage_history") List<TriageHistory> triageHistory,
                           @JsonProperty("triage_departments") List<TriageDepartment> triageDepartments) {}
    /** An active department as the triage prompt sees it: its name and what it does (null: the name only). */
    public record TriageDepartment(UUID id, String name, String duty) {}
    public record DutyChange(String duty, String reason) {}
    /** One activation or rollback of the triage prompt. No row yet means the keyword rule only. */
    public record TriageHistory(UUID id, String prompt, String previous, String kind, UUID run, String reason,
                                OffsetDateTime time) {}
    public record TriageSwitch(@JsonProperty("gate_eval_run_id") UUID run, String reason,
                               @JsonProperty("expected_active_prompt") String expectedActive) {}
    public record Switch(@JsonProperty("gate_eval_run_id") UUID run, String reason,
                         @JsonProperty("expected_active_version") UUID expectedActive) {}
}
