// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S070] 2026-12-26 서버 여러 대 조율의 Redis 구현(이름 잠금·서버 전체 칸·처리 중 표시·서버 간 알림)
package com.ekl.framework.cluster;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Coordination shared by every Core server through Redis. Keys live under {@code ekl:cluster:}, inside the key
 * pattern the Core Redis user may touch. Every lock and slot carries a lease so a server that dies while holding one
 * cannot block the others for longer than that.
 *
 * <p>Slots: holders and waiters are two sorted sets scored by when they expire. One script removes expired entries,
 * then grants a free slot to the oldest waiter (or to a newcomer when nobody waits), so waiting is first come, first
 * served across servers. A waiting caller asks again every {@link #POLL}.
 */
public final class RedisCluster implements ClusterLocks, ClusterPermits, ClusterMarks, ClusterEvents {
    private static final Logger log = LoggerFactory.getLogger(RedisCluster.class);
    static final String PREFIX = "ekl:cluster:";
    static final Duration POLL = Duration.ofMillis(50);

    private static final RedisScript<Long> RELEASE = RedisScript.of("""
            if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) end
            return 0
            """, Long.class);

    /** 1 = slot taken, 0 = waiting in the queue, -1 = queue full. */
    private static final RedisScript<Long> ACQUIRE = RedisScript.of("""
            local now = tonumber(ARGV[1])
            redis.call('zremrangebyscore', KEYS[1], '-inf', now)
            redis.call('zremrangebyscore', KEYS[2], '-inf', now)
            local token = ARGV[4]
            local first = redis.call('zrange', KEYS[2], 0, 0)[1]
            if redis.call('zcard', KEYS[1]) < tonumber(ARGV[2]) and (first == nil or first == token) then
              redis.call('zadd', KEYS[1], ARGV[5], token)
              redis.call('zrem', KEYS[2], token)
              redis.call('pexpire', KEYS[1], ARGV[7])
              return 1
            end
            if redis.call('zscore', KEYS[2], token) then return 0 end
            if redis.call('zcard', KEYS[2]) >= tonumber(ARGV[3]) then return -1 end
            redis.call('zadd', KEYS[2], ARGV[6], token)
            redis.call('pexpire', KEYS[2], ARGV[7])
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer listeners;
    private final String node;
    private final Clock clock;

    public RedisCluster(StringRedisTemplate redis, RedisMessageListenerContainer listeners, String node) {
        this(redis, listeners, node, Clock.systemUTC());
    }

    RedisCluster(StringRedisTemplate redis, RedisMessageListenerContainer listeners, String node, Clock clock) {
        this.redis = redis;
        this.listeners = listeners;
        this.node = node;
        this.clock = clock;
    }

    @Override
    public boolean tryRun(String name, Duration lease, Runnable work) {
        var key = PREFIX + "lock:" + name;
        var token = token();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, lease))) return false;
        try {
            work.run();
            return true;
        } finally {
            redis.execute(RELEASE, List.of(key), token);
        }
    }

    @Override
    public Permit acquire(String name, ClusterSettings.Pool pool) {
        var holders = PREFIX + "permit:" + name + ":holders";
        var waiters = PREFIX + "permit:" + name + ":waiters";
        var token = token();
        long deadline = clock.millis() + pool.maxWait().toMillis();
        long keep = Math.max(pool.lease().toMillis(), pool.maxWait().toMillis()) * 2;
        while (true) {
            long now = clock.millis();
            Long result = redis.execute(ACQUIRE, List.of(holders, waiters), String.valueOf(now),
                    String.valueOf(pool.permits()), String.valueOf(pool.queue()), token,
                    String.valueOf(now + pool.lease().toMillis()), String.valueOf(deadline), String.valueOf(keep));
            if (result != null && result == 1) {
                var released = new AtomicBoolean();
                return () -> {
                    if (released.compareAndSet(false, true)) redis.opsForZSet().remove(holders, token);
                };
            }
            if (result == null || result < 0) throw new ClusterBusyException(name, "queue full");
            if (now >= deadline) {
                redis.opsForZSet().remove(waiters, token);
                throw new ClusterBusyException(name, "wait exceeded");
            }
            try {
                Thread.sleep(Math.min(POLL.toMillis(), Math.max(1, deadline - now)));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                redis.opsForZSet().remove(waiters, token);
                throw new ClusterBusyException(name, "interrupted");
            }
        }
    }

    @Override
    public boolean markIfAbsent(String key, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(PREFIX + "mark:" + key, node, ttl));
    }

    @Override
    public void mark(String key, Duration ttl) {
        redis.opsForValue().set(PREFIX + "mark:" + key, node, ttl);
    }

    @Override
    public void clear(String key) {
        redis.delete(PREFIX + "mark:" + key);
    }

    @Override
    public void publish(String channel, String message) {
        redis.convertAndSend(PREFIX + "event:" + channel, message);
    }

    @Override
    public void subscribe(String channel, Consumer<String> listener) {
        listeners.addMessageListener((message, pattern) -> {
            try {
                listener.accept(new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8));
            } catch (RuntimeException failure) {
                log.warn("cluster event listener failed channel={} reason={}", channel, failure.getMessage());
            }
        }, new ChannelTopic(PREFIX + "event:" + channel));
    }

    private String token() {
        return node + ":" + UUID.randomUUID();
    }
}
