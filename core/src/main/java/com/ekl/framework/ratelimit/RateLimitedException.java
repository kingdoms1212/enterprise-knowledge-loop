// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 사용자별 질의 횟수 제한(Redis 토큰 버킷)
// [S099] 2027-01-01 업무 예외(429)로: Retry-After 머리글과 code·retry_after_seconds는 웹 층 처리기가 그대로 붙임
package com.ekl.framework.ratelimit;

import com.ekl.framework.exception.ErrorCode;
import com.ekl.framework.exception.TooManyRequestsException;

/** 429 with Retry-After (seconds) and a problem detail code. */
public class RateLimitedException extends TooManyRequestsException {
    public RateLimitedException(ErrorCode code, long retryAfterSeconds) {
        code(code);
        with("retry_after_seconds", retryAfterSeconds);
        header("Retry-After", Long.toString(retryAfterSeconds));
    }
}
