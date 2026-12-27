// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S066] 2026-12-20 세션을 DB에서 Redis로 (세션 문맥은 세션 안, 30초 재확인)
package com.ekl.core.it;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The session store every Core test context uses. The Core user is an ACL user without admin commands such as CONFIG,
 * as in production; expiry events are switched on in the server command (spring.session.data.redis.configure-action=none).
 */
public final class TestRedis {
    private static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withExposedPorts(6379)
            .withCommand("redis-server", "--notify-keyspace-events", "Egx", "--user", "default", "off",
                    "--user", "ekl_core", "on", ">test-redis", "~ekl:*", "&*", "+@all", "-@admin", "-@dangerous", "+info");

    static {
        REDIS.start();
    }

    private TestRedis() {
    }

    /** [S070] A connection as the Core ACL user, for tests that build their own Redis clients. */
    public static org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory connections() {
        var config = new org.springframework.data.redis.connection.RedisStandaloneConfiguration(REDIS.getHost(),
                REDIS.getMappedPort(6379));
        config.setUsername("ekl_core");
        config.setPassword("test-redis");
        var factory = new org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory(config);
        factory.afterPropertiesSet();
        factory.start();
        return factory;
    }

    /** Host and port, not a URL: a URL would override the separate user name and password. */
    public static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.ssl.enabled", () -> "false");
        registry.add("spring.data.redis.username", () -> "ekl_core");
        registry.add("spring.data.redis.password", () -> "test-redis");
    }
}
