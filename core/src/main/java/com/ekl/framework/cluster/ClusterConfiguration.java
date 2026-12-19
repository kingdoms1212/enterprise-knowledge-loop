// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import java.util.ArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Picks the cluster implementation. Only {@code local} exists in this step: switching clustering on with
 * {@code provider=redis} (or {@code session.store=redis}) stops startup with the settings checked, so nobody runs
 * several servers believing they are coordinated when they are not.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClusterSettings.class)
public class ClusterConfiguration {
    private static final Logger log = LoggerFactory.getLogger(ClusterConfiguration.class);

    @Bean
    LocalCluster cluster(ClusterSettings settings) {
        check(settings);
        log.info("cluster provider={} sessionStore={}", settings.effectiveProvider(), settings.session().store());
        return new LocalCluster();
    }

    static void check(ClusterSettings settings) {
        if (!settings.enabled()) return;
        var problems = new ArrayList<String>();
        if (settings.provider() == ClusterSettings.Provider.REDIS || settings.session().store() == ClusterSettings.SessionStore.REDIS) {
            var redis = settings.redis();
            if (redis.url().isBlank()) problems.add("ekl.cluster.redis.url is required");
            if (redis.ssl() && !redis.url().isBlank() && !redis.url().startsWith("rediss://")) {
                problems.add("ekl.cluster.redis.url must start with rediss:// while ekl.cluster.redis.ssl is true");
            }
            if (redis.username().isBlank() || redis.password().isBlank()) {
                problems.add("ekl.cluster.redis.username and password are required (Redis ACL user)");
            }
            problems.add("the Redis implementation is not built yet; keep ekl.cluster.enabled=false");
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("ekl.cluster settings: " + String.join("; ", problems));
        }
    }
}
