// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
// [S107] 2027-01-01 문서 등록·변경 Controller를 문서 객체 Service 쪽(core/document)으로 옮기며 그 변환도 여기로
package com.ekl.core.document.controller;

import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.document.DocumentChange;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.common.folder.FolderSummary;
import com.ekl.core.document.DocumentCategory;
import com.ekl.core.document.DocumentDetail;
import com.ekl.core.document.DocumentLibrary;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class DocumentConverter {
    private DocumentConverter() {
    }

    static DocumentCategorySuggestionResponse response(DocumentCategory.Suggestion m) {
        if (m == null) return null;
        return new DocumentCategorySuggestionResponse(
                m.category(),
                m.reason(),
                m.flags(),
                m.mode(),
                m.createdAt());
    }

    static DocumentCategoryViewResponse response(DocumentCategory.View m) {
        if (m == null) return null;
        return new DocumentCategoryViewResponse(
                m.category(),
                m.decidedAt(),
                m.overrideReason(),
                response(m.suggestion()),
                m.decide());
    }

    static DocumentDetailActionsResponse response(DocumentDetail.Actions m) {
        if (m == null) return null;
        return new DocumentDetailActionsResponse(
                m.uploadVersion(),
                m.publish(),
                m.retire());
    }

    static DocumentDetailPolicySummaryResponse response(DocumentDetail.PolicySummary m) {
        if (m == null) return null;
        return new DocumentDetailPolicySummaryResponse(
                m.origin(),
                m.classificationLevel());
    }

    static DocumentDetailResponse response(DocumentDetail m) {
        if (m == null) return null;
        return new DocumentDetailResponse(
                response(m.document()),
                Convert.list(m.versions(), x0 -> response(x0)),
                response(m.policy()),
                response(m.actions()),
                m.emergencyUntil(),
                response(m.category()));
    }

    static DocumentLibraryCapabilitiesResponse response(DocumentLibrary.Capabilities m) {
        if (m == null) return null;
        return new DocumentLibraryCapabilitiesResponse(
                m.upload(),
                m.manageFolders());
    }

    static DocumentLibraryDocumentRowResponse response(DocumentLibrary.DocumentRow m) {
        if (m == null) return null;
        return new DocumentLibraryDocumentRowResponse(
                response(m.document()),
                m.classificationLevel(),
                m.policyOrigin(),
                m.updatedAt());
    }

    static DocumentLibraryFolderRowResponse response(DocumentLibrary.FolderRow m) {
        if (m == null) return null;
        return new DocumentLibraryFolderRowResponse(
                response(m.folder()),
                m.rowVersion(),
                m.manage());
    }

    static DocumentSummaryResponse response(DocumentSummary m) {
        if (m == null) return null;
        return new DocumentSummaryResponse(
                m.id(),
                m.title(),
                m.ownerDepartmentId(),
                m.folderId(),
                m.currentVersionId(),
                m.versionNumber(),
                m.parseStatus(),
                m.rowVersion());
    }

    static DocumentVersionSummaryResponse response(DocumentVersionSummary m) {
        if (m == null) return null;
        return new DocumentVersionSummaryResponse(
                m.id(),
                m.versionNumber(),
                m.parseStatus(),
                m.publishState(),
                m.createdAt());
    }

    static FolderSummaryResponse response(FolderSummary m) {
        if (m == null) return null;
        return new FolderSummaryResponse(
                m.id(),
                m.name(),
                m.ownerDepartmentId(),
                m.parentId());
    }

    static DocumentChange.PolicyPreview model(DocumentChangePolicyPreviewRequest r) {
        if (r == null) return null;
        return new DocumentChange.PolicyPreview(
                r.department(),
                r.classification(),
                r.folder());
    }

    static DocumentChange.Publish model(DocumentChangePublishRequest r) {
        if (r == null) return null;
        return new DocumentChange.Publish(
                r.expectedVersion());
    }

    static DocumentChange.Retire model(DocumentChangeRetireRequest r) {
        if (r == null) return null;
        return new DocumentChange.Retire(
                r.reason(),
                r.expectedVersion());
    }

    static RegistrationPolicyPreviewResponse response(RegistrationPolicyPreview m) {
        if (m == null) return null;
        return new RegistrationPolicyPreviewResponse(
                m.origin(),
                m.sourceName(),
                m.classificationLevel(),
                m.sharingScope(),
                Convert.list(m.rules(), x0 -> response(x0)));
    }

    static RegistrationPolicyPreviewRuleSummaryResponse response(RegistrationPolicyPreview.RuleSummary m) {
        if (m == null) return null;
        return new RegistrationPolicyPreviewRuleSummaryResponse(
                m.action(),
                m.effect());
    }
}
