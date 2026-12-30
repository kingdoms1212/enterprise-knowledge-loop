// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.audit;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;

public record ResourceAccessAudit(SessionContext session, UUID personId, UUID resourceId, String resourceType,
                                  String action, boolean allowed, String reasonCode, Long policyRevision) {
}
