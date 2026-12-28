// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 사용자별 질의 횟수 제한(Redis 토큰 버킷)
package com.ekl.framework.ratelimit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/** The question limit uses the Redis connection sessions already use (spring.data.redis). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(QueryLimitSettings.class)
public class RateLimitConfiguration {
    private static final Logger log = LoggerFactory.getLogger(RateLimitConfiguration.class);

    @Bean
    @Qualifier("queryLimit")
    RateLimiter queryLimit(QueryLimitSettings settings, StringRedisTemplate redis) {
        if (!settings.enabled()) {
            log.info("query limit off");
            return key -> RateLimiter.Decision.ALLOWED;
        }
        log.info("query limit capacity={} refill-per-minute={}", settings.capacity(), settings.refillPerMinute());
        return new RedisRateLimiter(redis, "query", settings.capacity(), settings.refillPerMinute());
    }
}
