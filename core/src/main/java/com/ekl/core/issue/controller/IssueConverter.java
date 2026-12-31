// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.issue.controller;

import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class IssueConverter {
    private IssueConverter() {
    }

    static IntakeChangeImportResultResponse response(IntakeChange.ImportResult m) {
        if (m == null) return null;
        return new IntakeChangeImportResultResponse(
                m.acceptedCount(),
                m.duplicateCount());
    }

    static IntakeChange.Intake model(IntakeChangeIntakeRequest r) {
        if (r == null) return null;
        return new IntakeChange.Intake(
                r.title(),
                r.body(),
                r.departmentId(),
                r.customerId(),
                r.productCode(),
                r.receivedAt(),
                r.channel(),
                r.urgency(),
                r.externalId());
    }

    static IntakeChange.Triage model(IntakeChangeTriageRequest r) {
        if (r == null) return null;
        return new IntakeChange.Triage(
                r.type(),
                r.urgency(),
                r.department(),
                r.handler(),
                r.relatedDepartments(),
                r.overrideReason(),
                r.expectedVersion());
    }

    static IssueChange.Close model(IssueChangeCloseRequest r) {
        if (r == null) return null;
        return new IssueChange.Close(
                r.type(),
                r.note(),
                model(r.outcome()),
                model(r.reference()),
                r.expectedVersion(),
                r.keepAsKnowledge());
    }

    static IssueChange.Decide model(IssueChangeDecideRequest r) {
        if (r == null) return null;
        return new IssueChange.Decide(
                r.decision(),
                r.reason(),
                r.analysis(),
                r.expectedVersion());
    }

    static IssueChange.Duplicate model(IssueChangeDuplicateRequest r) {
        if (r == null) return null;
        return new IssueChange.Duplicate(
                r.target(),
                r.note(),
                r.expectedVersion());
    }

    static IssueChangeHandlerOptionResponse response(IssueChange.HandlerOption m) {
        if (m == null) return null;
        return new IssueChangeHandlerOptionResponse(
                m.id(),
                m.name());
    }

    static IssueChangeHandlerOptionsResponse response(IssueChange.HandlerOptions m) {
        if (m == null) return null;
        return new IssueChangeHandlerOptionsResponse(
                m.current(),
                Convert.list(m.candidates(), x0 -> response(x0)));
    }

    static IssueChange.Handler model(IssueChangeHandlerRequest r) {
        if (r == null) return null;
        return new IssueChange.Handler(
                r.id(),
                r.reason(),
                r.expectedVersion());
    }

    static IssueChange.KnowledgeSetting model(IssueChangeKnowledgeSettingRequest r) {
        if (r == null) return null;
        return new IssueChange.KnowledgeSetting(
                r.enabled(),
                r.expectedVersion());
    }

    static IssueChange.LinkRemoval model(IssueChangeLinkRemovalRequest r) {
        if (r == null) return null;
        return new IssueChange.LinkRemoval(
                r.reason());
    }

    static IssueChange.Link model(IssueChangeLinkRequest r) {
        if (r == null) return null;
        return new IssueChange.Link(
                r.target(),
                r.type(),
                r.note());
    }

    static IssueChange.Outcome model(IssueChangeOutcomeRequest r) {
        if (r == null) return null;
        return new IssueChange.Outcome(
                r.result(),
                r.summary(),
                r.applicability(),
                r.limitations());
    }

    static IssueChange.Reference model(IssueChangeReferenceRequest r) {
        if (r == null) return null;
        return new IssueChange.Reference(
                r.document(),
                r.knowledge(),
                r.reason());
    }

    static IssueCollaboration.Action model(IssueCollaborationActionRequest r) {
        if (r == null) return null;
        return new IssueCollaboration.Action(
                r.description());
    }

    static IssueCollaborationDepartmentResponse response(IssueCollaboration.Department m) {
        if (m == null) return null;
        return new IssueCollaborationDepartmentResponse(
                m.id(),
                m.name());
    }

    static IssueCollaborationEntryResponse response(IssueCollaboration.Entry m) {
        if (m == null) return null;
        return new IssueCollaborationEntryResponse(
                m.id(),
                m.kind(),
                m.value(),
                m.text());
    }

    static IssueCollaboration.Opinion model(IssueCollaborationOpinionRequest r) {
        if (r == null) return null;
        return new IssueCollaboration.Opinion(
                r.stance(),
                r.body());
    }

    static IssueCollaborationRecordsResponse response(IssueCollaboration.Records m) {
        if (m == null) return null;
        return new IssueCollaborationRecordsResponse(
                m.canRespond(),
                m.canWrite(),
                m.canAddAction(),
                Convert.list(m.entries(), x0 -> response(x0)));
    }

    static IssueCollaboration.Reference model(IssueCollaborationReferenceRequest r) {
        if (r == null) return null;
        return new IssueCollaboration.Reference(
                r.document(),
                r.knowledge(),
                r.usage(),
                r.reason());
    }

    static IssueCollaboration.Request model(IssueCollaborationRequest r) {
        if (r == null) return null;
        return new IssueCollaboration.Request(
                r.department(),
                r.type(),
                r.required(),
                r.note(),
                r.dueAt());
    }

    static IssueCollaborationTaskResponse response(IssueCollaboration.Task m) {
        if (m == null) return null;
        return new IssueCollaborationTaskResponse(
                m.id(),
                m.issueId(),
                m.departmentId(),
                m.department(),
                m.type(),
                m.required(),
                m.status(),
                m.note(),
                m.completion(),
                m.dueAt(),
                m.assignee(),
                m.rowVersion(),
                m.lastReason());
    }

    static IssueCollaborationTasksResponse response(IssueCollaboration.Tasks m) {
        if (m == null) return null;
        return new IssueCollaborationTasksResponse(
                Convert.list(m.items(), x0 -> response(x0)),
                m.canRequest(),
                m.canManage(),
                Convert.list(m.departments(), x0 -> response(x0)));
    }

    static IssueCollaboration.Transition model(IssueCollaborationTransitionRequest r) {
        if (r == null) return null;
        return new IssueCollaboration.Transition(
                r.version(),
                r.assignee(),
                r.completion(),
                r.reason());
    }

    static IssueWorkspaceCapabilitiesResponse response(IssueWorkspace.Capabilities m) {
        if (m == null) return null;
        return new IssueWorkspaceCapabilitiesResponse(
                m.intake(),
                m.csvImport(),
                m.triage());
    }

    static IssueWorkspaceDecisionResponse response(IssueWorkspace.Decision m) {
        if (m == null) return null;
        return new IssueWorkspaceDecisionResponse(
                m.description(),
                m.reason(),
                m.decidedAt());
    }

    static IssueWorkspaceDetailResponse response(IssueWorkspace.Detail m) {
        if (m == null) return null;
        return new IssueWorkspaceDetailResponse(
                response(m.issue()),
                m.cleanText(),
                m.productCode(),
                m.urgencyHint(),
                m.rowVersion(),
                response(m.proposal()),
                m.department(),
                m.type(),
                m.urgency(),
                m.closeNote(),
                response(m.decision()),
                response(m.outcome()),
                Convert.list(m.links(), x0 -> response(x0)),
                m.pendingTasks(),
                m.knowledgeRequested(),
                m.canTriage(),
                m.canReadRaw(),
                m.canDecide(),
                m.canLink(),
                m.canDraftKnowledge());
    }

    static IssueWorkspaceLinkResponse response(IssueWorkspace.Link m) {
        if (m == null) return null;
        return new IssueWorkspaceLinkResponse(
                m.id(),
                m.type(),
                m.direction(),
                m.issueId(),
                m.issueNo(),
                m.title(),
                m.state(),
                m.note());
    }

    static IssueWorkspaceOutcomeResponse response(IssueWorkspace.Outcome m) {
        if (m == null) return null;
        return new IssueWorkspaceOutcomeResponse(
                m.result(),
                m.summary(),
                m.state());
    }

    static IssueWorkspaceProposalResponse response(IssueWorkspace.Proposal m) {
        if (m == null) return null;
        return new IssueWorkspaceProposalResponse(
                m.type(),
                m.urgency(),
                m.department(),
                m.mode(),
                m.relatedDepartments(),
                Convert.list(m.references(), x0 -> response(x0)),
                m.reason(),
                m.manualCheck(),
                m.promptVersion());
    }

    static IssueWorkspaceRawResponse response(IssueWorkspace.Raw m) {
        if (m == null) return null;
        return new IssueWorkspaceRawResponse(
                m.title(),
                m.body());
    }

    static IssueWorkspaceReferenceResponse response(IssueWorkspace.Reference m) {
        if (m == null) return null;
        return new IssueWorkspaceReferenceResponse(
                m.id(),
                m.title());
    }

    static IssueWorkspaceRowResponse response(IssueWorkspace.Row m) {
        if (m == null) return null;
        return new IssueWorkspaceRowResponse(
                m.id(),
                m.issueNo(),
                m.title(),
                m.state(),
                m.channel(),
                m.piiStatus(),
                m.closedReason(),
                m.closeType(),
                m.receivedAt(),
                m.synthetic());
    }

    static IssueWorkspaceSimilarResponse response(IssueWorkspace.Similar m) {
        if (m == null) return null;
        return new IssueWorkspaceSimilarResponse(
                response(m.issue()),
                m.level());
    }
}
