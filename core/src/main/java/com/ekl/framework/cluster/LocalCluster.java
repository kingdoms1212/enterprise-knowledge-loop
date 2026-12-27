// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One server: every coordination stays in this process, which is what a single Core has always done. Leases are not
 * needed here because a lock or slot cannot outlive the process holding it.
 */
public final class LocalCluster implements ClusterLocks, ClusterPermits, ClusterMarks, ClusterEvents {
    private static final Logger log = LoggerFactory.getLogger(LocalCluster.class);
    private final Clock clock;
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();
    private final Map<String, Slots> pools = new ConcurrentHashMap<>();
    private final Map<String, Instant> marks = new ConcurrentHashMap<>();
    private final Map<String, List<Consumer<String>>> listeners = new ConcurrentHashMap<>();

    public LocalCluster() {
        this(Clock.systemUTC());
    }

    LocalCluster(Clock clock) {
        this.clock = clock;
    }

    @Override
    public boolean tryRun(String name, Duration lease, Runnable work) {
        var lock = locks.computeIfAbsent(name, key -> new ReentrantLock());
        if (!lock.tryLock()) return false;
        try {
            work.run();
            return true;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Permit acquire(String name, ClusterSettings.Pool pool) {
        var slots = pools.computeIfAbsent(name, key -> new Slots(pool));
        if (!slots.available.tryAcquire()) {
            if (slots.waiting.incrementAndGet() > slots.queue) {
                slots.waiting.decrementAndGet();
                throw new ClusterBusyException(name, "queue full");
            }
            try {
                if (!slots.available.tryAcquire(slots.wait.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new ClusterBusyException(name, "wait exceeded");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ClusterBusyException(name, "interrupted");
            } finally {
                slots.waiting.decrementAndGet();
            }
        }
        var released = new AtomicBoolean();
        return () -> {
            if (released.compareAndSet(false, true)) slots.available.release();
        };
    }

    @Override
    public boolean markIfAbsent(String key, Duration ttl) {
        var now = clock.instant();
        var until = now.plus(ttl);
        var set = new AtomicBoolean();
        marks.compute(key, (k, current) -> {
            if (current != null && current.isAfter(now)) return current;
            set.set(true);
            return until;
        });
        if (marks.size() > 10_000) marks.values().removeIf(expiry -> !expiry.isAfter(now));
        return set.get();
    }

    @Override
    public void mark(String key, Duration ttl) {
        marks.put(key, clock.instant().plus(ttl));
    }

    @Override
    public void clear(String key) {
        marks.remove(key);
    }

    @Override
    public void publish(String channel, String message) {
        for (var listener : listeners.getOrDefault(channel, List.of())) {
            try {
                listener.accept(message);
            } catch (RuntimeException failure) {
                log.warn("cluster event listener failed channel={} reason={}", channel, failure.getMessage());
            }
        }
    }

    @Override
    public void subscribe(String channel, Consumer<String> listener) {
        listeners.computeIfAbsent(channel, key -> new CopyOnWriteArrayList<>()).add(listener);
    }

    private static final class Slots {
        final Semaphore available;
        final AtomicInteger waiting = new AtomicInteger();
        final int queue;
        final Duration wait;

        Slots(ClusterSettings.Pool pool) {
            this.available = new Semaphore(pool.permits(), true);
            this.queue = pool.queue();
            this.wait = pool.maxWait();
        }
    }
}
