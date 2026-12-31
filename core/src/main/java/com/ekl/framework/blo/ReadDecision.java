// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 조회 템플릿이 받는 권한 판정(구현은 common/acl의 AccessDecision)
package com.ekl.framework.blo;

import java.util.UUID;

import com.ekl.framework.dao.ReadScope;

/** The permission layer's decision on one resource: a scope when allowed, the reason code either way. */
public interface ReadDecision {
    /** The scope the row is read under; null when refused. */
    ReadScope scope();

    String reasonCode();

    /** The person the decision was made for (audit). */
    UUID personId();

    /** Allowed only through an emergency grant. */
    boolean emergency();

    /** The policy revision the decision used (audit); null when refused. */
    Long policyRevision();

    default boolean allowed() {
        return scope() != null;
    }
}
