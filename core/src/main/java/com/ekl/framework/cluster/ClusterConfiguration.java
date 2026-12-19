// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Picks the cluster implementation. Only {@code local} exists in this step: switching clustering on with
 * {@code provider=redis} stops startup, so nobody runs
 * several servers believing they are coordinated when they are not.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClusterSettings.class)
public class ClusterConfiguration {
    private static final Logger log = LoggerFactory.getLogger(ClusterConfiguration.class);

    @Bean
    LocalCluster cluster(ClusterSettings settings) {
        check(settings);
        log.info("cluster provider={}", settings.effectiveProvider());
        return new LocalCluster();
    }

    static void check(ClusterSettings settings) {
        if (settings.effectiveProvider() == ClusterSettings.Provider.REDIS) {
            throw new IllegalStateException("ekl.cluster settings: the Redis provider is not built yet; "
                    + "keep ekl.cluster.enabled=false or ekl.cluster.provider=local");
        }
    }
}
