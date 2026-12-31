// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.retrieval.controller;

import com.ekl.core.retrieval.DocumentQuery;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.core.retrieval.PipelineManagement;
import com.ekl.core.retrieval.RagTrace;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class RetrievalConverter {
    private RetrievalConverter() {
    }

    static DocumentQueryEvidencePathResponse response(DocumentQuery.EvidencePath m) {
        if (m == null) return null;
        return new DocumentQueryEvidencePathResponse(
                m.seedTitle(),
                m.via(),
                m.relations(),
                m.reached());
    }

    static DocumentQuery.Request model(DocumentQueryRequest r) {
        if (r == null) return null;
        return new DocumentQuery.Request(
                r.question(),
                r.topK(),
                r.issueId());
    }

    static DocumentQueryResponse response(DocumentQuery.Response m) {
        if (m == null) return null;
        return new DocumentQueryResponse(
                m.requestId(),
                m.status(),
                m.outcomeReason(),
                m.degraded(),
                m.generationMode(),
                m.answer(),
                Convert.list(m.sources(), x0 -> response(x0)));
    }

    static DocumentQuerySourceResponse response(DocumentQuery.Source m) {
        if (m == null) return null;
        return new DocumentQuerySourceResponse(
                m.citationKey(),
                m.documentId(),
                m.versionId(),
                m.versionNumber(),
                m.title(),
                m.page(),
                m.paragraph(),
                m.knowledgeVersionId(),
                response(m.evidencePath()));
    }

    static EvaluationCoverageResponse response(Evaluation.Coverage m) {
        if (m == null) return null;
        return new EvaluationCoverageResponse(
                m.pipeline(),
                m.total(),
                m.keywordReady(),
                m.vectorReady());
    }

    static EvaluationFeedbackCandidateResponse response(Evaluation.FeedbackCandidate m) {
        if (m == null) return null;
        return new EvaluationFeedbackCandidateResponse(
                m.id(),
                m.rating(),
                m.reasonCode(),
                m.reason(),
                m.createdAt(),
                m.author(),
                m.requestStatus(),
                m.outcomeReason(),
                m.retrievalConfig(),
                m.promoted());
    }

    static Evaluation.ItemInput model(EvaluationItemInputRequest r) {
        if (r == null) return null;
        return new Evaluation.ItemInput(
                r.group(),
                r.question(),
                r.subjectEmployeeNo(),
                r.expectedTitles(),
                r.forbiddenTitles(),
                r.expectedStatus(),
                r.canary(),
                r.expectedType(),
                r.expectedDepartment());
    }

    static Evaluation.PromoteInput model(EvaluationPromoteInputRequest r) {
        if (r == null) return null;
        return new Evaluation.PromoteInput(
                r.question(),
                r.expectedTitles(),
                r.forbiddenTitles(),
                r.subjectEmployeeNo());
    }

    static EvaluationPromotedResponse response(Evaluation.Promoted m) {
        if (m == null) return null;
        return new EvaluationPromotedResponse(
                m.set(),
                m.version(),
                m.items());
    }

    static Evaluation.RunInput model(EvaluationRunInputRequest r) {
        if (r == null) return null;
        return new Evaluation.RunInput(
                r.evalSet(),
                r.triagePrompt());
    }

    static EvaluationRunResultResponse response(Evaluation.RunResult m) {
        if (m == null) return null;
        return new EvaluationRunResultResponse(
                m.id(),
                m.verdict(),
                m.leaks(),
                m.securityPassed(),
                m.metrics());
    }

    static Evaluation.SetInput model(EvaluationSetInputRequest r) {
        if (r == null) return null;
        return new Evaluation.SetInput(
                r.task(),
                r.split(),
                r.version(),
                Convert.list(r.items(), x0 -> model(x0)));
    }

    static EvaluationSetSummaryResponse response(Evaluation.SetSummary m) {
        if (m == null) return null;
        return new EvaluationSetSummaryResponse(
                m.id(),
                m.task(),
                m.split(),
                m.version(),
                m.items());
    }

    static PipelineManagement.DutyChange model(PipelineManagementDutyChangeRequest r) {
        if (r == null) return null;
        return new PipelineManagement.DutyChange(
                r.duty(),
                r.reason());
    }

    static PipelineManagementHistoryResponse response(PipelineManagement.History m) {
        if (m == null) return null;
        return new PipelineManagementHistoryResponse(
                m.id(),
                m.version(),
                m.previous(),
                m.kind(),
                m.run(),
                m.reason(),
                m.time());
    }

    static PipelineManagementOverviewResponse response(PipelineManagement.Overview m) {
        if (m == null) return null;
        return new PipelineManagementOverviewResponse(
                m.active(),
                Convert.list(m.pipelines(), x0 -> response(x0)),
                Convert.list(m.runs(), x0 -> response(x0)),
                Convert.list(m.history(), x0 -> response(x0)),
                Convert.list(m.coverage(), x0 -> response(x0)),
                Convert.list(m.sets(), x0 -> response(x0)),
                Convert.list(m.feedback(), x0 -> response(x0)),
                m.triagePrompt(),
                Convert.list(m.triageHistory(), x0 -> response(x0)),
                Convert.list(m.triageDepartments(), x0 -> response(x0)));
    }

    static PipelineManagement.RulesSwitch model(PipelineManagementRulesSwitchRequest r) {
        if (r == null) return null;
        return new PipelineManagement.RulesSwitch(
                r.reason(),
                r.expectedActive());
    }

    static PipelineManagementRunResponse response(PipelineManagement.Run m) {
        if (m == null) return null;
        return new PipelineManagementRunResponse(
                m.id(),
                m.pipeline(),
                m.task(),
                m.split(),
                m.verdict(),
                m.leaks(),
                m.securityPassed(),
                m.finishedAt(),
                m.metrics(),
                m.criteria());
    }

    static PipelineManagement.Switch model(PipelineManagementSwitchRequest r) {
        if (r == null) return null;
        return new PipelineManagement.Switch(
                r.run(),
                r.reason(),
                r.expectedActive());
    }

    static PipelineManagementTriageDepartmentResponse response(PipelineManagement.TriageDepartment m) {
        if (m == null) return null;
        return new PipelineManagementTriageDepartmentResponse(
                m.id(),
                m.name(),
                m.duty());
    }

    static PipelineManagementTriageHistoryResponse response(PipelineManagement.TriageHistory m) {
        if (m == null) return null;
        return new PipelineManagementTriageHistoryResponse(
                m.id(),
                m.prompt(),
                m.previous(),
                m.kind(),
                m.run(),
                m.reason(),
                m.time());
    }

    static PipelineManagement.TriageSwitch model(PipelineManagementTriageSwitchRequest r) {
        if (r == null) return null;
        return new PipelineManagement.TriageSwitch(
                r.run(),
                r.reason(),
                r.expectedActive());
    }

    static PipelineManagementVersionResponse response(PipelineManagement.Version m) {
        if (m == null) return null;
        return new PipelineManagementVersionResponse(
                m.id(),
                m.code(),
                m.backend());
    }

    static RagTraceDetailResponse response(RagTrace.Detail m) {
        if (m == null) return null;
        return new RagTraceDetailResponse(
                response(m.summary()),
                m.pipeline(),
                m.policyEpoch(),
                m.filterAclCount(),
                m.stageMs(),
                m.generationMode(),
                m.flags(),
                m.inputTokens(),
                m.outputTokens(),
                Convert.list(m.sources(), x0 -> response(x0)));
    }

    static RagTracePathResponse response(RagTrace.Path m) {
        if (m == null) return null;
        return new RagTracePathResponse(
                m.complete(),
                m.seedTitle(),
                m.via(),
                m.relations(),
                m.reached(),
                m.hops());
    }

    static RagTraceSourceResponse response(RagTrace.Source m) {
        if (m == null) return null;
        return new RagTraceSourceResponse(
                m.stage(),
                m.rank(),
                m.score(),
                m.keywordRank(),
                m.vectorRank(),
                m.citationKey(),
                m.chunkRef(),
                m.resourceType(),
                m.readable(),
                m.title(),
                m.versionNumber(),
                m.snippet(),
                m.graphHops(),
                response(m.path()));
    }

    static RagTraceSummaryResponse response(RagTrace.Summary m) {
        if (m == null) return null;
        return new RagTraceSummaryResponse(
                m.id(),
                m.createdAt(),
                m.requester(),
                m.status(),
                m.reason(),
                m.config(),
                m.latencyMs(),
                m.retrieved(),
                m.reranked(),
                m.context(),
                m.cited());
    }
}
