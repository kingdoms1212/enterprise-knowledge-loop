// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.common.document.controller;

import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.document.DocumentChange;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class DocumentConverter {
    private DocumentConverter() {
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
