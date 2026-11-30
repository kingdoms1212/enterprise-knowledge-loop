// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
package com.ekl.core.ai;

public class AiCallFailure extends RuntimeException {
    private final boolean retryable;

    AiCallFailure(String code, boolean retryable) {
        super(code);
        this.retryable = retryable;
    }

    public boolean retryable() {
        return retryable;
    }
}
