// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S096] 2026-12-31 실패 기록은 고정 코드만(작업 운영 화면 응답에 Java 예외 이름이 나가지 않게), 예외 이름은 서버 로그에만
// [S108] 2027-01-01 Service와 flow가 같이 쓰도록 실패 코드 규칙을 모델 패키지로
package com.ekl.core.distribution;

import com.ekl.framework.exception.BusinessException;

/** The stored and shown code of a delivery failure. */
public final class DistributionFailures {
    /** The code for a failure that is not a refused call. */
    public static final String DELIVERY_FAILED = "DELIVERY_FAILED";

    private DistributionFailures() {
    }

    /** HTTP_<status> for a refused call, else one fixed code: the exception itself goes only to the server log. */
    public static String code(RuntimeException failure) {
        return failure instanceof BusinessException status ? "HTTP_" + status.status() : DELIVERY_FAILED;
    }
}
