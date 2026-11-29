package com.ekl.common.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.jdbc.PostgreSqlJdbcIndexedSessionRepositoryCustomizer;

/**
 * Session attributes are written with a PostgreSQL upsert. Without it, two requests of the same session that create
 * the same attribute at once (for example the CSRF token right after login) both INSERT and one fails with a
 * duplicate key, which surfaced as a 500 on a parallel screen request.
 */
@Configuration(proxyBeanMethods = false)
class SessionStoreConfig {
    @Bean
    PostgreSqlJdbcIndexedSessionRepositoryCustomizer sessionAttributeUpsert() {
        return new PostgreSqlJdbcIndexedSessionRepositoryCustomizer();
    }
}
