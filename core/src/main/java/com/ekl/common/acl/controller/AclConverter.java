// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.common.acl.controller;

import com.ekl.common.acl.EmergencyAccess;
import com.ekl.common.acl.NoReader;
import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class AclConverter {
    private AclConverter() {
    }

    static EmergencyAccess.Close model(EmergencyAccessCloseRequest r) {
        if (r == null) return null;
        return new EmergencyAccess.Close(
                r.reason(),
                r.expectedVersion());
    }

    static EmergencyAccess.Decision model(EmergencyAccessDecisionRequest r) {
        if (r == null) return null;
        return new EmergencyAccess.Decision(
                r.decision(),
                r.reason(),
                r.expectedVersion());
    }

    static EmergencyAccessItemResponse response(EmergencyAccess.Item m) {
        if (m == null) return null;
        return new EmergencyAccessItemResponse(
                m.id(),
                m.resourceId(),
                m.resourceType(),
                m.ownerDepartment(),
                m.classification(),
                m.requester(),
                m.reason(),
                m.minutes(),
                m.state(),
                m.expired(),
                m.createdAt(),
                m.expiresAt(),
                m.decisionReason(),
                m.revokeReason(),
                m.rowVersion(),
                m.canDecide(),
                m.canRevoke(),
                m.canCancel());
    }

    static EmergencyAccess.Request model(EmergencyAccessRequest r) {
        if (r == null) return null;
        return new EmergencyAccess.Request(
                r.resourceId(),
                r.reason(),
                r.minutes());
    }

    static NoReaderItemResponse response(NoReader.Item m) {
        if (m == null) return null;
        return new NoReaderItemResponse(
                m.id(),
                m.resourceId(),
                m.resourceType(),
                m.ownerDepartment(),
                m.classification(),
                m.detectedBy(),
                m.detectedAt(),
                m.title(),
                m.canRequestEmergency());
    }

    static NoReader.Resolve model(NoReaderResolveRequest r) {
        if (r == null) return null;
        return new NoReader.Resolve(
                r.resolution(),
                r.note());
    }

    static PolicyChange.Apply model(PolicyChangeApplyRequest r) {
        if (r == null) return null;
        return new PolicyChange.Apply(
                model(r.edit()),
                r.reason(),
                r.previewHash(),
                r.version());
    }

    static PolicyChange.Decision model(PolicyChangeDecisionRequest r) {
        if (r == null) return null;
        return new PolicyChange.Decision(
                r.decision(),
                r.reason(),
                r.version());
    }

    static PolicyChange.Edit model(PolicyChangeEditRequest r) {
        if (r == null) return null;
        return new PolicyChange.Edit(
                Convert.list(r.add(), x0 -> model(x0)),
                Convert.list(r.remove(), x0 -> model(x0)),
                r.detach());
    }

    static PolicyChangeEditResponse response(PolicyChange.Edit m) {
        if (m == null) return null;
        return new PolicyChangeEditResponse(
                Convert.list(m.add(), x0 -> response(x0)),
                Convert.list(m.remove(), x0 -> response(x0)),
                m.detach());
    }

    static PolicyChangeFolderResponse response(PolicyChange.Folder m) {
        if (m == null) return null;
        return new PolicyChangeFolderResponse(
                m.id(),
                m.name());
    }

    static PolicyChange.Move model(PolicyChangeMoveRequest r) {
        if (r == null) return null;
        return new PolicyChange.Move(
                r.folder(),
                r.keepOverride(),
                r.reason(),
                r.version());
    }

    static PolicyChangeMoveResponse response(PolicyChange.Move m) {
        if (m == null) return null;
        return new PolicyChangeMoveResponse(
                m.folder(),
                m.keepOverride(),
                m.reason(),
                m.version());
    }

    static PolicyChangePendingResponse response(PolicyChange.Pending m) {
        if (m == null) return null;
        return new PolicyChangePendingResponse(
                m.id(),
                m.resourceId(),
                m.type(),
                m.reason(),
                m.state(),
                m.version(),
                m.createdAt(),
                response(m.edit()),
                response(m.move()));
    }

    static PolicyChangePreviewResponse response(PolicyChange.Preview m) {
        if (m == null) return null;
        return new PolicyChangePreviewResponse(
                m.direction(),
                m.hash(),
                m.version(),
                m.folders(),
                m.documents(),
                m.inheritedExceptions(),
                m.independentOverrides());
    }

    static PolicyChangePrincipalResponse response(PolicyChange.Principal m) {
        if (m == null) return null;
        return new PolicyChangePrincipalResponse(
                m.id(),
                m.label(),
                m.kind());
    }

    static PolicyChangeResultResponse response(PolicyChange.Result m) {
        if (m == null) return null;
        return new PolicyChangeResultResponse(
                m.id(),
                m.requestId(),
                m.version());
    }

    static PolicyChange.Rule model(PolicyChangeRuleRequest r) {
        if (r == null) return null;
        return new PolicyChange.Rule(
                r.principalId(),
                r.action(),
                r.effect(),
                r.validFrom(),
                r.expiresAt());
    }

    static PolicyChangeRuleResponse response(PolicyChange.Rule m) {
        if (m == null) return null;
        return new PolicyChangeRuleResponse(
                m.principalId(),
                m.action(),
                m.effect(),
                m.validFrom(),
                m.expiresAt());
    }

    static PolicyChangeViewResponse response(PolicyChange.View m) {
        if (m == null) return null;
        return new PolicyChangeViewResponse(
                m.version(),
                m.rowVersion(),
                m.origin(),
                m.canEdit(),
                Convert.list(m.rules(), x0 -> response(x0)),
                Convert.list(m.principals(), x0 -> response(x0)),
                Convert.list(m.destinations(), x0 -> response(x0)));
    }
}
