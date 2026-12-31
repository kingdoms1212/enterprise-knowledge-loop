// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S107] 2027-01-01 framework ReadDecision 구현(기본 조회 템플릿이 받음)
package com.ekl.common.acl;

import java.util.UUID;

public record AccessDecision(ResourceReadScope scope, String reasonCode, UUID personId, boolean emergency)
        implements com.ekl.framework.blo.ReadDecision {
    @Override
    public boolean allowed() {
        return scope != null;
    }

    @Override
    public Long policyRevision() {
        return scope == null ? null : scope.policyRevision();
    }
}
