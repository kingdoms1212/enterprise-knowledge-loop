// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.knowledge.controller;

import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.KnowledgeDraftEdit;
import com.ekl.core.knowledge.KnowledgeFollowUp;
import com.ekl.core.knowledge.KnowledgeRetirement;
import com.ekl.core.knowledge.KnowledgeReview;
import com.ekl.core.knowledge.KnowledgeSourceChange;
import com.ekl.core.knowledge.KnowledgeWorkspace;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class KnowledgeConverter {
    private KnowledgeConverter() {
    }

    static IssueKnowledge model(IssueKnowledgeRequest r) {
        if (r == null) return null;
        return new IssueKnowledge(
                r.title(),
                r.applicability(),
                r.expectedVersion());
    }

    static KnowledgeDraftEdit model(KnowledgeDraftEditRequest r) {
        if (r == null) return null;
        return new KnowledgeDraftEdit(
                r.body(),
                r.acl(),
                r.expectedVersion());
    }

    static KnowledgeFollowUpCandidateResponse response(KnowledgeFollowUp.Candidate m) {
        if (m == null) return null;
        return new KnowledgeFollowUpCandidateResponse(
                m.id(),
                m.signal(),
                Convert.list(m.issues(), x0 -> response(x0)),
                response(m.knowledge()),
                m.createdAt(),
                m.rowVersion(),
                m.canPromote());
    }

    static KnowledgeFollowUp.Dismiss model(KnowledgeFollowUpDismissRequest r) {
        if (r == null) return null;
        return new KnowledgeFollowUp.Dismiss(
                r.reason(),
                r.expectedVersion());
    }

    static KnowledgeFollowUpIssueRefResponse response(KnowledgeFollowUp.IssueRef m) {
        if (m == null) return null;
        return new KnowledgeFollowUpIssueRefResponse(
                m.id(),
                m.title());
    }

    static KnowledgeFollowUpKnowledgeRefResponse response(KnowledgeFollowUp.KnowledgeRef m) {
        if (m == null) return null;
        return new KnowledgeFollowUpKnowledgeRefResponse(
                m.knowledgeId(),
                m.versionId(),
                m.title(),
                m.versionNumber(),
                m.feedbackCount(),
                m.reasons());
    }

    static KnowledgeFollowUp.Promote model(KnowledgeFollowUpPromoteRequest r) {
        if (r == null) return null;
        return new KnowledgeFollowUp.Promote(
                r.issueId(),
                r.expectedVersion());
    }

    static KnowledgeFollowUpPromotedResponse response(KnowledgeFollowUp.Promoted m) {
        if (m == null) return null;
        return new KnowledgeFollowUpPromotedResponse(
                m.issueId(),
                m.knowledgeId(),
                m.versionId(),
                m.rowVersion());
    }

    static KnowledgeFollowUp.ReviewComplete model(KnowledgeFollowUpReviewCompleteRequest r) {
        if (r == null) return null;
        return new KnowledgeFollowUp.ReviewComplete(
                r.nextReviewAt(),
                r.expectedVersion());
    }

    static KnowledgeFollowUpReviewDueResponse response(KnowledgeFollowUp.ReviewDue m) {
        if (m == null) return null;
        return new KnowledgeFollowUpReviewDueResponse(
                m.knowledgeId(),
                m.versionId(),
                m.title(),
                m.versionNumber(),
                m.reviewDueAt(),
                m.rowVersion());
    }

    static KnowledgeRetirement model(KnowledgeRetirementRequest r) {
        if (r == null) return null;
        return new KnowledgeRetirement(
                r.reason(),
                r.expectedVersion());
    }

    static KnowledgeReview.Adjustment model(KnowledgeReviewAdjustmentRequest r) {
        if (r == null) return null;
        return new KnowledgeReview.Adjustment(
                r.department(),
                r.reason());
    }

    static KnowledgeReview.Decision model(KnowledgeReviewDecisionRequest r) {
        if (r == null) return null;
        return new KnowledgeReview.Decision(
                r.decision(),
                r.reason(),
                r.expectedVersion());
    }

    static KnowledgeReviewLineDepartmentResponse response(KnowledgeReview.LineDepartment m) {
        if (m == null) return null;
        return new KnowledgeReviewLineDepartmentResponse(
                m.id(),
                m.name());
    }

    static KnowledgeReviewLinePreviewResponse response(KnowledgeReview.LinePreview m) {
        if (m == null) return null;
        return new KnowledgeReviewLinePreviewResponse(
                Convert.list(m.agreements(), x0 -> response(x0)),
                response(m.finalDepartment()),
                Convert.list(m.departments(), x0 -> response(x0)));
    }

    static KnowledgeReviewStepResponse response(KnowledgeReview.Step m) {
        if (m == null) return null;
        return new KnowledgeReviewStepResponse(
                m.id(),
                m.state(),
                m.rowVersion(),
                m.canDecide(),
                m.reason(),
                m.kind());
    }

    static KnowledgeReview.Submit model(KnowledgeReviewSubmitRequest r) {
        if (r == null) return null;
        return new KnowledgeReview.Submit(
                r.reason(),
                r.expectedVersion(),
                Convert.list(r.agreementAdd(), x0 -> model(x0)),
                Convert.list(r.agreementExclude(), x0 -> model(x0)));
    }

    static KnowledgeSourceChange model(KnowledgeSourceChangeRequest r) {
        if (r == null) return null;
        return new KnowledgeSourceChange(
                r.documentVersion(),
                r.locator(),
                r.expectedVersion());
    }

    static KnowledgeWorkspaceAiDraftResponse response(KnowledgeWorkspace.AiDraft m) {
        if (m == null) return null;
        return new KnowledgeWorkspaceAiDraftResponse(
                m.draftedBy(),
                m.status(),
                m.model(),
                m.prompt(),
                m.title(),
                m.body(),
                m.errorCode(),
                m.edited(),
                m.createdAt());
    }

    static KnowledgeWorkspaceDetailResponse response(KnowledgeWorkspace.Detail m) {
        if (m == null) return null;
        return new KnowledgeWorkspaceDetailResponse(
                response(m.version()),
                m.body(),
                m.rowVersion(),
                m.canEdit(),
                m.canSubmit(),
                response(m.approval()),
                Convert.list(m.sources(), x0 -> response(x0)),
                m.canWithdraw(),
                m.canDistribute(),
                response(m.aiDraft()));
    }

    static KnowledgeWorkspaceRowResponse response(KnowledgeWorkspace.Row m) {
        if (m == null) return null;
        return new KnowledgeWorkspaceRowResponse(
                m.id(),
                m.knowledgeId(),
                m.title(),
                m.versionNumber(),
                m.kind(),
                m.state());
    }

    static KnowledgeWorkspaceSourceResponse response(KnowledgeWorkspace.Source m) {
        if (m == null) return null;
        return new KnowledgeWorkspaceSourceResponse(
                m.documentId(),
                m.issueId(),
                m.title(),
                m.versionNumber(),
                m.locator(),
                m.current(),
                m.id(),
                m.role());
    }

    static NewKnowledgeCreatedResponse response(NewKnowledge.Created m) {
        if (m == null) return null;
        return new NewKnowledgeCreatedResponse(
                m.knowledgeId(),
                m.versionId());
    }

    static NewKnowledge model(NewKnowledgeRequest r) {
        if (r == null) return null;
        return new NewKnowledge(
                r.title(),
                r.kind(),
                r.body(),
                Convert.list(r.sources(), x0 -> model(x0)),
                r.classification(),
                r.acl(),
                r.sharing());
    }

    static NewKnowledge.Source model(NewKnowledgeSourceRequest r) {
        if (r == null) return null;
        return new NewKnowledge.Source(
                r.role(),
                r.document(),
                r.issueId(),
                r.outcome(),
                r.locator());
    }
}
