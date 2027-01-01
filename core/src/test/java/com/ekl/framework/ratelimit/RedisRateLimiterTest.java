// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 질의 횟수 제한 토큰 버킷을 실제 Redis(Core ACL 사용자)로 확인
// [S109] 2027-01-01 채움 속도를 2초에 한 개로: 느린 기계에서 1.1초 대기가 두 개를 채워 흔들리던 시험
package com.ekl.framework.ratelimit;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import com.ekl.core.it.TestRedis;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Two limiters on one Redis stand for two Core servers counting one person's questions. */
class RedisRateLimiterTest {
    private static LettuceConnectionFactory connections;
    private static StringRedisTemplate redis;

    @BeforeAll
    static void connect() {
        connections = TestRedis.connections();
        redis = new StringRedisTemplate(connections);
    }

    @AfterAll
    static void stop() {
        connections.destroy();
    }

    @Test
    void twoServersShareOneBucketAndItRefills() throws Exception {
        // 30 a minute: one token every 2 s, so a slow machine (up to 1.8 s late) still sees exactly one new token.
        var serverA = new RedisRateLimiter(redis, "query", 3, 30);
        var serverB = new RedisRateLimiter(redis, "query", 3, 30);
        var person = UUID.randomUUID().toString();
        assertThat(serverA.take(person).allowed()).isTrue();
        assertThat(serverB.take(person).allowed()).isTrue();
        assertThat(serverA.take(person).allowed()).isTrue();
        var refused = serverB.take(person);
        assertThat(refused.allowed()).isFalse();
        assertThat(refused.retryAfterSeconds()).isEqualTo(2);
        // Somebody else has a bucket of their own.
        assertThat(serverB.take(UUID.randomUUID().toString()).allowed()).isTrue();
        // The bucket expires once it would be full again; nothing stays in Redis for an idle person.
        assertThat(redis.getExpire(serverA.key(person))).isBetween(1L, 8L);
        Thread.sleep(2200);
        assertThat(serverA.take(person).allowed()).isTrue();
        assertThat(serverA.take(person).allowed()).isFalse();
    }

    @Test
    void concurrentQuestionsNeverTakeMoreThanTheBucket() throws Exception {
        var person = UUID.randomUUID().toString();
        var limiters = new RedisRateLimiter[] {new RedisRateLimiter(redis, "query", 5, 1),
                new RedisRateLimiter(redis, "query", 5, 1)};
        var pool = Executors.newFixedThreadPool(8);
        try {
            var calls = new ArrayList<Callable<Boolean>>();
            for (int i = 0; i < 40; i++) {
                var limiter = limiters[i % 2];
                calls.add(() -> limiter.take(person).allowed());
            }
            long allowed = 0;
            for (var result : pool.invokeAll(calls)) if (result.get()) allowed++;
            assertThat(allowed).isEqualTo(5);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void anUnreachableRedisLetsTheQuestionThrough() {
        var broken = new org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory(
                new org.springframework.data.redis.connection.RedisStandaloneConfiguration("127.0.0.1", 1));
        broken.afterPropertiesSet();
        broken.start();
        try {
            var limiter = new RedisRateLimiter(new StringRedisTemplate(broken), "query", 1, 1);
            assertThat(limiter.take("anyone").allowed()).isTrue();
        } finally {
            broken.destroy();
        }
    }
}
