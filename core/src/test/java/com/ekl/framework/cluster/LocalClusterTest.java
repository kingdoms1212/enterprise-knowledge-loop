// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalClusterTest {

    @Test
    void lockSkipsWhileHeldAndRunsAfterwards() throws Exception {
        var cluster = new LocalCluster();
        var inside = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var holder = new Thread(() -> cluster.tryRun("daily", Duration.ofMinutes(1), () -> {
            inside.countDown();
            await(release);
        }));
        holder.start();
        assertThat(inside.await(5, TimeUnit.SECONDS)).isTrue();

        var ran = new AtomicBoolean();
        assertThat(cluster.tryRun("daily", Duration.ofMinutes(1), () -> ran.set(true))).isFalse();
        assertThat(ran).isFalse();

        release.countDown();
        holder.join(5000);
        assertThat(cluster.tryRun("daily", Duration.ofMinutes(1), () -> ran.set(true))).isTrue();
        assertThat(ran).isTrue();
    }

    @Test
    void permitsRefuseBeyondQueueAndTimeOut() throws Exception {
        var cluster = new LocalCluster();
        var pool = new ClusterSettings.Pool(1, 1, Duration.ofSeconds(5), Duration.ofMinutes(5));
        var first = cluster.acquire("generation", pool);

        var waiter = new AtomicReference<ClusterPermits.Permit>();
        var waiting = new Thread(() -> waiter.set(cluster.acquire("generation", pool)));
        waiting.start();
        Thread.sleep(200);

        // The one running and the one waiting fill the pool: a third is refused at once.
        assertThatThrownBy(() -> cluster.acquire("generation", pool)).isInstanceOf(ClusterBusyException.class)
                .hasMessageContaining("queue full");

        first.close();
        first.close(); // closing twice gives back one slot only
        waiting.join(5000);
        assertThat(waiter.get()).isNotNull();

        var shortWait = new ClusterSettings.Pool(1, 1, Duration.ofMillis(50), Duration.ofMinutes(5));
        assertThatThrownBy(() -> cluster.acquire("generation", shortWait)).isInstanceOf(ClusterBusyException.class);
        waiter.get().close();
        cluster.acquire("generation", pool).close();
    }

    @Test
    void marksExpire() {
        var now = new AtomicReference<>(Instant.parse("2026-12-20T00:00:00Z"));
        var clock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        var cluster = new LocalCluster(clock);
        assertThat(cluster.markIfAbsent("q:a", Duration.ofSeconds(30))).isTrue();
        assertThat(cluster.markIfAbsent("q:a", Duration.ofSeconds(30))).isFalse();
        now.set(now.get().plusSeconds(31));
        assertThat(cluster.markIfAbsent("q:a", Duration.ofSeconds(30))).isTrue();
        cluster.clear("q:a");
        assertThat(cluster.markIfAbsent("q:a", Duration.ofSeconds(30))).isTrue();
    }

    @Test
    void eventsReachListenersAndOneFailureDoesNotStopOthers() {
        var cluster = new LocalCluster();
        var received = new ArrayList<String>();
        cluster.subscribe("ekl:session-context", message -> { throw new IllegalStateException("boom"); });
        cluster.subscribe("ekl:session-context", received::add);
        cluster.publish("ekl:session-context", "account-1");
        cluster.publish("other", "ignored");
        assertThat(received).containsExactly("account-1");
    }

    @Test
    void defaultsKeepOneServerBehaviour() {
        var settings = bind(Map.of());
        assertThat(settings.enabled()).isFalse();
        assertThat(settings.effectiveProvider()).isEqualTo(ClusterSettings.Provider.LOCAL);
        assertThat(settings.session().store()).isEqualTo(ClusterSettings.SessionStore.JDBC);
        assertThat(settings.redis().ssl()).isTrue();
        assertThat(settings.generation().permits()).isEqualTo(1);
        assertThat(settings.generation().queue()).isEqualTo(8);
        assertThat(settings.queryDedup()).isZero();
        ClusterConfiguration.check(settings);

        // Redis named but clustering off: still one server, no error.
        ClusterConfiguration.check(bind(Map.of("ekl.cluster.provider", "redis")));
    }

    @Test
    void redisSwitchedOnStopsStartupWithEveryProblemNamed() {
        assertThatThrownBy(() -> ClusterConfiguration.check(bind(Map.of(
                "ekl.cluster.enabled", "true", "ekl.cluster.provider", "redis",
                "ekl.cluster.redis.url", "redis://cache:6379"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rediss://")
                .hasMessageContaining("username and password")
                .hasMessageContaining("not built yet");

        assertThatThrownBy(() -> ClusterConfiguration.check(bind(Map.of(
                "ekl.cluster.enabled", "true", "ekl.cluster.session.store", "redis"))))
                .hasMessageContaining("ekl.cluster.redis.url is required");
    }

    @Test
    void applicationYamlBindsToTheSameDefaults() throws Exception {
        var sources = new org.springframework.boot.env.YamlPropertySourceLoader()
                .load("application", new org.springframework.core.io.ClassPathResource("application.yml"));
        var environment = new org.springframework.core.env.StandardEnvironment();
        sources.forEach(environment.getPropertySources()::addLast);
        var settings = Binder.get(environment).bind("ekl.cluster", ClusterSettings.class).get();
        assertThat(settings.enabled()).isFalse();
        assertThat(settings.provider()).isEqualTo(ClusterSettings.Provider.LOCAL);
        assertThat(settings.redis().keyPrefix()).isEqualTo("ekl:");
        assertThat(settings.redis().ssl()).isTrue();
        assertThat(settings.session().invalidationChannel()).isEqualTo("ekl:session-context");
        assertThat(settings.generation().maxWait()).isEqualTo(Duration.ofSeconds(30));
        assertThat(settings.queryDedup()).isZero();
    }

    private static ClusterSettings bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("ekl.cluster", ClusterSettings.class);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
