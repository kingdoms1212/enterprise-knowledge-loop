// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.distribution.controller;

import com.ekl.core.distribution.DistributionInbox;
import com.ekl.core.distribution.DistributionPlan;
import com.ekl.core.distribution.DistributionPreview;
import com.ekl.core.distribution.TargetDepartmentNode;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class DistributionConverter {
    private DistributionConverter() {
    }

    static DistributionInboxItemResponse response(DistributionInbox.Item m) {
        if (m == null) return null;
        return new DistributionInboxItemResponse(
                m.id(),
                m.versionId(),
                m.title(),
                m.versionNumber(),
                m.deliveredAt(),
                m.acknowledgedAt());
    }

    static DistributionPlan model(DistributionPlanRequest r) {
        if (r == null) return null;
        return new DistributionPlan(
                r.version(),
                r.departments(),
                r.reason(),
                r.ackRequired(),
                r.includeDescendants(),
                r.excluded());
    }

    static DistributionPreviewDepartmentResponse response(DistributionPreview.Department m) {
        if (m == null) return null;
        return new DistributionPreviewDepartmentResponse(
                m.id(),
                m.name(),
                m.withinScope(),
                m.people(),
                m.readable(),
                m.outOfScope(),
                m.clearanceShort());
    }

    static DistributionPreview.Request model(DistributionPreviewRequest r) {
        if (r == null) return null;
        return new DistributionPreview.Request(
                r.version(),
                r.departments(),
                r.includeDescendants(),
                r.excluded());
    }

    static DistributionPreviewResultResponse response(DistributionPreview.Result m) {
        if (m == null) return null;
        return new DistributionPreviewResultResponse(
                Convert.list(m.departments(), x0 -> response(x0)),
                m.people(),
                m.readable(),
                m.outOfScope(),
                m.clearanceShort());
    }

    static TargetDepartmentNodeResponse response(TargetDepartmentNode m) {
        if (m == null) return null;
        return new TargetDepartmentNodeResponse(
                m.id(),
                m.name(),
                m.parentId());
    }
}
