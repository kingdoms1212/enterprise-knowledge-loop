// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 사용자별 질의 횟수 제한(Redis 토큰 버킷)
package com.ekl.framework.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How many questions one account may ask (ekl.query-limit). A bucket of {@code capacity} questions refills at
 * {@code refillPerMinute}; an empty bucket answers 429 with Retry-After. The bucket lives in Redis, so every Core
 * server counts the same questions. {@code enabled=false} turns the limit off.
 */
@ConfigurationProperties(prefix = "ekl.query-limit")
public record QueryLimitSettings(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("20") int capacity,
        @DefaultValue("20") int refillPerMinute) {

    public QueryLimitSettings {
        if (capacity < 1) throw new IllegalArgumentException("ekl.query-limit.capacity must be at least 1");
        if (refillPerMinute < 1) throw new IllegalArgumentException("ekl.query-limit.refill-per-minute must be at least 1");
    }
}
