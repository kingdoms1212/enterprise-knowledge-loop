// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S096] 2026-12-31 배포 실패 기록은 고정 코드만: Java 예외 이름·메시지가 작업 운영 응답에 나가지 않음
package com.ekl.core.distribution.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class DistributionFailureCodeTest {
    @Test
    void anUnexpectedFailureIsStoredAsOneFixedCode() {
        var code = DistributionDeliveryServiceImpl.failureCode(new IllegalStateException("select * from secret_table"));
        assertThat(code).isEqualTo("DELIVERY_FAILED").doesNotContain("Exception").doesNotContain("secret");
    }

    @Test
    void aRefusedCallKeepsOnlyItsStatus() {
        assertThat(DistributionDeliveryServiceImpl.failureCode(new ResponseStatusException(HttpStatus.FORBIDDEN, "why")))
                .isEqualTo("HTTP_403");
    }
}
