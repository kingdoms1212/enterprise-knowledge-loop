// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.common.organization.controller;

import com.ekl.common.organization.DepartmentSuccession;
import com.ekl.framework.web.Convert;

/** 이 영역 Controller의 변환: 요청 DTO → 모델(model), 모델 → 응답 DTO(response). 변환은 여기서만 한다. */
final class OrganizationConverter {
    private OrganizationConverter() {
    }

    static DepartmentSuccession.Approval model(DepartmentSuccessionApprovalRequest r) {
        if (r == null) return null;
        return new DepartmentSuccession.Approval(
                r.kind(),
                r.version(),
                r.comment());
    }

    static DepartmentSuccession.Change model(DepartmentSuccessionChangeRequest r) {
        if (r == null) return null;
        return new DepartmentSuccession.Change(
                r.version(),
                r.reason());
    }

    static DepartmentSuccession.Create model(DepartmentSuccessionCreateRequest r) {
        if (r == null) return null;
        return new DepartmentSuccession.Create(
                r.source(),
                r.successor(),
                r.effectiveAt());
    }

    static DepartmentSuccessionDashboardResponse response(DepartmentSuccession.Dashboard m) {
        if (m == null) return null;
        return new DepartmentSuccessionDashboardResponse(
                Convert.list(m.events(), x0 -> response(x0)),
                Convert.list(m.departments(), x0 -> response(x0)),
                m.canManage(),
                m.canApprovePolicy());
    }

    static DepartmentSuccessionDepartmentResponse response(DepartmentSuccession.Department m) {
        if (m == null) return null;
        return new DepartmentSuccessionDepartmentResponse(
                m.id(),
                m.name());
    }

    static DepartmentSuccessionEventResponse response(DepartmentSuccession.Event m) {
        if (m == null) return null;
        return new DepartmentSuccessionEventResponse(
                m.id(),
                m.source(),
                m.successor(),
                m.author(),
                m.state(),
                m.version(),
                m.effectiveAt(),
                m.resources(),
                m.highClass(),
                m.impactHash());
    }

    static DepartmentSuccessionItemResponse response(DepartmentSuccession.Item m) {
        if (m == null) return null;
        return new DepartmentSuccessionItemResponse(
                m.resourceId(),
                m.resourceType(),
                m.classificationLevel(),
                m.state());
    }
}
