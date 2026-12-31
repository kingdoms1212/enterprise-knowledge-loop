// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S096] 2026-12-31 배포 실패 기록은 고정 코드만: Java 예외 이름·메시지가 작업 운영 응답에 나가지 않음
// [S099] 2027-01-01 업무 예외 타입으로 확인
// [S108] 2027-01-01 실패 코드 규칙은 모델 패키지 DistributionFailures
package com.ekl.core.distribution.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import com.ekl.framework.exception.ForbiddenException;

class DistributionFailureCodeTest {
    @Test
    void anUnexpectedFailureIsStoredAsOneFixedCode() {
        var code = com.ekl.core.distribution.DistributionFailures.code(new IllegalStateException("select * from secret_table"));
        assertThat(code).isEqualTo("DELIVERY_FAILED").doesNotContain("Exception").doesNotContain("secret");
    }

    @Test
    void aRefusedCallKeepsOnlyItsStatus() {
        assertThat(com.ekl.core.distribution.DistributionFailures.code(new ForbiddenException("why")))
                .isEqualTo("HTTP_403");
    }
}
