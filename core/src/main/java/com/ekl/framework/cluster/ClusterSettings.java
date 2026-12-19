// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S065] 2026-12-20 서버 여러 대(N중화)용 클러스터 인터페이스와 Redis 설정값
package com.ekl.framework.cluster;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for running several Core servers (review/cluster/n-redundancy-review-2026-12-20.md). Off by default: with
 * {@code enabled=false} every coordination stays in this process and sessions stay in PostgreSQL, as before.
 *
 * <p>What goes where: work done on every question (generation slots, repeated-question marks, session and session
 * context) belongs in the shared memory store (Redis); work that must change together with data (job claims, business
 * locks, evaluation run records) stays in PostgreSQL.
 */
@ConfigurationProperties(prefix = "ekl.cluster")
public record ClusterSettings(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("local") Provider provider,
        @DefaultValue("") String nodeId,
        @DefaultValue Redis redis,
        @DefaultValue Session session,
        @DefaultValue Lock lock,
        @DefaultValue Pool generation,
        @DefaultValue("0s") Duration queryDedup) {

    public enum Provider { LOCAL, REDIS }

    public enum SessionStore { JDBC, REDIS }

    /** The provider in effect: {@code local} unless clustering is switched on. */
    public Provider effectiveProvider() {
        return enabled ? provider : Provider.LOCAL;
    }

    /**
     * Redis connection. TLS and an ACL user are on by default because sessions travel between servers through it.
     *
     * @param url        {@code rediss://host:port} (TLS) or {@code redis://host:port}; several nodes separated by commas
     * @param keyPrefix  prefix of every key, so one Redis can serve several environments
     */
    public record Redis(
            @DefaultValue("") String url,
            @DefaultValue("") String username,
            @DefaultValue("") String password,
            @DefaultValue("true") boolean ssl,
            @DefaultValue("") String caFile,
            @DefaultValue("0") int database,
            @DefaultValue("ekl:") String keyPrefix,
            @DefaultValue("2s") Duration connectTimeout,
            @DefaultValue("2s") Duration commandTimeout) {
    }

    /**
     * @param store          where HTTP sessions live; {@code jdbc} is today's table
     * @param contextCacheTtl how long a server may reuse a session's department and permissions before reading them
     *                       again; a permission change also clears it on every server. {@code 0s} means no cache
     */
    public record Session(
            @DefaultValue("jdbc") SessionStore store,
            @DefaultValue("0s") Duration contextCacheTtl,
            @DefaultValue("ekl:session-context") String invalidationChannel) {
    }

    /** @param lease how long a named lock outlives a server that died while holding it */
    public record Lock(@DefaultValue("300s") Duration lease) {
    }

    /**
     * A slot pool counted across all servers.
     *
     * @param permits how many run at once
     * @param queue   how many may wait; more are refused at once
     * @param maxWait the longest wait in the queue
     * @param lease   how long a slot outlives a server that died while holding it
     */
    public record Pool(
            @DefaultValue("1") int permits,
            @DefaultValue("8") int queue,
            @DefaultValue("30s") Duration maxWait,
            @DefaultValue("300s") Duration lease) {

        public Pool {
            if (permits < 1) throw new IllegalArgumentException("ekl.cluster pool permits must be at least 1");
            if (queue < 0) throw new IllegalArgumentException("ekl.cluster pool queue must not be negative");
        }
    }
}
