// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
// [S070] 2026-12-26 Redis 공급자 연결: 켜면 서버 여러 대가 Redis로 조율
package com.ekl.framework.cluster;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * Picks the cluster implementation: this process alone ({@code local}, the default) or every Core server through
 * Redis ({@code ekl.cluster.enabled=true}, {@code ekl.cluster.provider=redis}). Redis uses the same spring.data.redis
 * connection as the sessions.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClusterSettings.class)
public class ClusterConfiguration {
    private static final Logger log = LoggerFactory.getLogger(ClusterConfiguration.class);
    static final String REDIS = "${ekl.cluster.enabled:false} and '${ekl.cluster.provider:local}'.equalsIgnoreCase('redis')";

    @Bean
    @ConditionalOnExpression("!(" + REDIS + ")")
    LocalCluster cluster(ClusterSettings settings) {
        log.info("cluster provider={}", settings.effectiveProvider());
        return new LocalCluster();
    }

    @Bean
    @ConditionalOnExpression(REDIS)
    RedisMessageListenerContainer clusterEventListeners(RedisConnectionFactory connections) {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connections);
        return container;
    }

    @Bean
    @ConditionalOnExpression(REDIS)
    RedisCluster redisCluster(ClusterSettings settings, StringRedisTemplate redis,
                              RedisMessageListenerContainer clusterEventListeners) {
        var node = node(settings);
        log.info("cluster provider=REDIS node={}", node);
        return new RedisCluster(redis, clusterEventListeners, node);
    }

    /** The configured node id, or host name and process id. */
    static String node(ClusterSettings settings) {
        if (!settings.nodeId().isBlank()) return settings.nodeId();
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (java.io.IOException unknown) {
            host = "unknown";
        }
        return host + "-" + ManagementFactory.getRuntimeMXBean().getPid();
    }
}
