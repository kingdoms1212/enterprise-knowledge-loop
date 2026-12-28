// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 사용자별 질의 횟수 제한(Redis 토큰 버킷)
package com.ekl.framework.ratelimit;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Token bucket in one Redis hash per key (tokens, last refill in ms), changed by one script so two servers never take
 * the same token. The script uses the Redis clock, so servers with different clocks count alike. The hash expires
 * once it would be full again. If Redis cannot be reached the question is let through and logged: the limit protects
 * the model from one person, it is not an access rule.
 */
public final class RedisRateLimiter implements RateLimiter {
    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);
    static final String PREFIX = "ekl:rate:";

    /** Returns {allowed (1/0), milliseconds until the next token}. */
    private static final RedisScript<List> TAKE = RedisScript.of("""
            local capacity = tonumber(ARGV[1])
            local rate = tonumber(ARGV[2]) / 60000
            local clock = redis.call('time')
            local now = tonumber(clock[1]) * 1000 + math.floor(tonumber(clock[2]) / 1000)
            local state = redis.call('hmget', KEYS[1], 'tokens', 'at')
            local tokens = tonumber(state[1])
            local at = tonumber(state[2])
            if tokens == nil or at == nil then tokens = capacity; at = now end
            if now > at then tokens = math.min(capacity, tokens + (now - at) * rate) end
            local allowed = 0
            local wait = 0
            if tokens >= 1 then
              tokens = tokens - 1
              allowed = 1
            else
              wait = math.ceil((1 - tokens) / rate)
            end
            redis.call('hset', KEYS[1], 'tokens', tostring(tokens), 'at', tostring(now))
            redis.call('pexpire', KEYS[1], math.ceil((capacity - tokens) / rate) + 1000)
            return {allowed, wait}
            """, List.class);

    private final StringRedisTemplate redis;
    private final String name;
    private final int capacity;
    private final int refillPerMinute;

    public RedisRateLimiter(StringRedisTemplate redis, String name, int capacity, int refillPerMinute) {
        this.redis = redis;
        this.name = name;
        this.capacity = capacity;
        this.refillPerMinute = refillPerMinute;
    }

    /** The Redis key of a bucket, e.g. ekl:rate:query:{account}. */
    public String key(String key) {
        return PREFIX + name + ":" + key;
    }

    @Override
    public Decision take(String key) {
        try {
            var result = redis.execute(TAKE, List.of(key(key)), Integer.toString(capacity), Integer.toString(refillPerMinute));
            if (result == null || result.size() < 2) return Decision.ALLOWED;
            if (((Number) result.get(0)).longValue() == 1) return Decision.ALLOWED;
            long waitMs = ((Number) result.get(1)).longValue();
            return new Decision(false, Math.max(1, (waitMs + 999) / 1000));
        } catch (DataAccessException unavailable) {
            log.warn("rate limit {} not checked: {}", name, unavailable.getMessage());
            return Decision.ALLOWED;
        }
    }
}
