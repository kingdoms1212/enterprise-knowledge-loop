// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S070] 2026-12-26 Redis 조율을 서버 두 대처럼 경쟁시켜 확인(실제 Redis, Core ACL 사용자)
package com.ekl.framework.cluster;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.ekl.core.it.TestRedis;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Two RedisCluster objects on one Redis stand for two Core servers. */
class RedisClusterTest {
    private static LettuceConnectionFactory connections;
    private static StringRedisTemplate redis;
    private static RedisMessageListenerContainer listenersA;
    private static RedisMessageListenerContainer listenersB;
    private static RedisCluster serverA;
    private static RedisCluster serverB;

    @BeforeAll
    static void servers() {
        connections = TestRedis.connections();
        redis = new StringRedisTemplate(connections);
        listenersA = container();
        listenersB = container();
        serverA = new RedisCluster(redis, listenersA, "core-a");
        serverB = new RedisCluster(redis, listenersB, "core-b");
    }

    @AfterAll
    static void stop() throws Exception {
        listenersA.destroy();
        listenersB.destroy();
        connections.destroy();
    }

    @Test
    void aNamedLockRunsOnOneServerOnly() throws Exception {
        var name = "batch:" + UUID.randomUUID();
        var inside = new CountDownLatch(1);
        var leave = new CountDownLatch(1);
        var pool = Executors.newSingleThreadExecutor();
        var first = pool.submit(() -> serverA.tryRun(name, Duration.ofMinutes(1), () -> {
            inside.countDown();
            await(leave);
        }));
        await(inside);
        assertThat(serverB.tryRun(name, Duration.ofMinutes(1), () -> { })).as("held by core-a").isFalse();
        leave.countDown();
        assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(serverB.tryRun(name, Duration.ofMinutes(1), () -> { })).as("released").isTrue();
        pool.shutdownNow();
    }

    @Test
    void aLockOfADeadServerEndsWithItsLease() throws Exception {
        var name = "batch:" + UUID.randomUUID();
        // core-a "dies" holding the lock: the key is set the way tryRun sets it, and never released
        redis.opsForValue().set(RedisCluster.PREFIX + "lock:" + name, "core-a:dead", Duration.ofMillis(300));
        assertThat(serverB.tryRun(name, Duration.ofMinutes(1), () -> { })).isFalse();
        Thread.sleep(400);
        assertThat(serverB.tryRun(name, Duration.ofMinutes(1), () -> { })).isTrue();
    }

    @Test
    void generationSlotsAreCountedAcrossServers() throws Exception {
        var name = "generation-" + UUID.randomUUID();
        var pool = new ClusterSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(1));
        var held = serverA.acquire(name, pool);
        var order = new CopyOnWriteArrayList<String>();
        var executor = Executors.newSingleThreadExecutor();
        var waiting = executor.submit(() -> {
            try (var permit = serverB.acquire(name, pool)) {
                order.add("core-b got the slot");
            }
        });
        // core-b waits in the one queue place; a third request on either server is refused at once
        waitUntil(() -> redis.opsForZSet().zCard(RedisCluster.PREFIX + "permit:" + name + ":waiters") == 1);
        assertThatThrownBy(() -> serverA.acquire(name, pool)).isInstanceOf(ClusterBusyException.class)
                .hasMessageContaining("queue full");
        assertThat(order).isEmpty();
        held.close();
        waiting.get(5, TimeUnit.SECONDS);
        assertThat(order).containsExactly("core-b got the slot");
        held.close(); // closing twice is harmless
        executor.shutdownNow();
    }

    @Test
    void concurrentRequestsNeverExceedThePermits() throws Exception {
        var name = "generation-" + UUID.randomUUID();
        var pool = new ClusterSettings.Pool(2, 20, Duration.ofSeconds(10), Duration.ofMinutes(1));
        var running = new AtomicInteger();
        var peak = new AtomicInteger();
        var executor = Executors.newFixedThreadPool(8);
        var done = new CountDownLatch(8);
        for (int i = 0; i < 8; i++) {
            var server = i % 2 == 0 ? serverA : serverB;
            executor.submit(() -> {
                try (var permit = server.acquire(name, pool)) {
                    peak.accumulateAndGet(running.incrementAndGet(), Math::max);
                    Thread.sleep(100);
                    running.decrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
                return null;
            });
        }
        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(peak.get()).as("slots in use at once, two servers").isEqualTo(2);
        executor.shutdownNow();
    }

    @Test
    void aWaitThatRunsOutGivesUpItsQueuePlace() {
        var name = "generation-" + UUID.randomUUID();
        var pool = new ClusterSettings.Pool(1, 1, Duration.ofMillis(300), Duration.ofMinutes(1));
        var held = serverA.acquire(name, pool);
        assertThatThrownBy(() -> serverB.acquire(name, pool)).hasMessageContaining("wait exceeded");
        assertThat(redis.opsForZSet().zCard(RedisCluster.PREFIX + "permit:" + name + ":waiters")).isZero();
        held.close();
    }

    @Test
    void aSlotOfADeadServerEndsWithItsLease() throws Exception {
        var name = "generation-" + UUID.randomUUID();
        var shortLease = new ClusterSettings.Pool(1, 1, Duration.ofSeconds(3), Duration.ofMillis(300));
        serverA.acquire(name, shortLease); // never closed: core-a died
        long started = System.nanoTime();
        try (var permit = serverB.acquire(name, shortLease)) {
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
        }
    }

    @Test
    void marksAreSharedAndExpire() throws Exception {
        var key = "work:graph:" + UUID.randomUUID();
        assertThat(serverA.markIfAbsent(key, Duration.ofMinutes(1))).isTrue();
        assertThat(serverB.markIfAbsent(key, Duration.ofMinutes(1))).isFalse();
        serverA.mark(key, Duration.ofMillis(200));
        Thread.sleep(300);
        assertThat(serverB.markIfAbsent(key, Duration.ofMinutes(1))).isTrue();
        serverB.clear(key);
        assertThat(serverA.markIfAbsent(key, Duration.ofMinutes(1))).isTrue();
    }

    @Test
    void eventsReachTheOtherServer() throws Exception {
        var channel = "session-context-" + UUID.randomUUID();
        var received = new CopyOnWriteArrayList<String>();
        var arrived = new CountDownLatch(1);
        serverB.subscribe(channel, message -> {
            received.add(message);
            arrived.countDown();
        });
        // subscription is asynchronous: publish until core-b hears it
        for (int i = 0; i < 50 && arrived.getCount() > 0; i++) {
            serverA.publish(channel, "account-1");
            arrived.await(100, TimeUnit.MILLISECONDS);
        }
        assertThat(received).contains("account-1");
    }

    @Test
    void theCoreUserCannotReachKeysOutsideItsPattern() {
        assertThatThrownBy(() -> redis.opsForValue().set("other:" + UUID.randomUUID(), "x"))
                .rootCause().hasMessageContaining("NOPERM");
        assertThat(List.of(RedisCluster.PREFIX)).allMatch(prefix -> prefix.startsWith("ekl:"));
    }

    private static RedisMessageListenerContainer container() {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connections);
        container.afterPropertiesSet();
        container.start();
        return container;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) Thread.sleep(20);
        assertThat(condition.getAsBoolean()).isTrue();
    }
}
