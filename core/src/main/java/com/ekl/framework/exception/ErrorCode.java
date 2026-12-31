// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S099] 2027-01-01 응답의 code 칸에 나가는 오류 코드(문자열은 예전과 같음)
package com.ekl.framework.exception;

/** The {@code code} property of a problem response; the name is the string clients see. */
public enum ErrorCode {
    AGREEMENT_READER_REQUIRED,
    ASSIGNMENT_CHANGED,
    ASSIGNMENT_REQUIRED,
    DRAFT_PLACEHOLDER,
    KNOWLEDGE_REJECTED,
    LOGIN_LOCKED,
    ORGANIZATION_BUSY,
    PRIMARY_DEPARTMENT_CANNOT_READ,
    QUERY_RATE_LIMITED,
    SESSION_REQUIRED
}
