// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 사용자별 질의 횟수 제한(Redis 토큰 버킷)
package com.ekl.framework.ratelimit;

/** Takes one token for a key, or says how long until one is back. */
public interface RateLimiter {
    Decision take(String key);

    /** @param retryAfterSeconds 0 when allowed; otherwise whole seconds until the next token */
    record Decision(boolean allowed, long retryAfterSeconds) {
        public static final Decision ALLOWED = new Decision(true, 0);
    }
}
