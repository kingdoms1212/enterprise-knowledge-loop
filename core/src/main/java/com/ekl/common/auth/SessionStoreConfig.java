// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S029] 2026-11-29 세션 속성 동시 저장 시 500 오류 수정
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
