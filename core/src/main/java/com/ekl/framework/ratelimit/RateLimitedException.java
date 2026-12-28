// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 사용자별 질의 횟수 제한(Redis 토큰 버킷)
package com.ekl.framework.ratelimit;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 429 with Retry-After (seconds) and a problem detail code. */
public class RateLimitedException extends ResponseStatusException {
    private final long retryAfterSeconds;

    public RateLimitedException(String code, long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS);
        this.retryAfterSeconds = retryAfterSeconds;
        getBody().setProperty("code", code);
        getBody().setProperty("retry_after_seconds", retryAfterSeconds);
    }

    @Override
    public HttpHeaders getHeaders() {
        var headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        return headers;
    }
}
