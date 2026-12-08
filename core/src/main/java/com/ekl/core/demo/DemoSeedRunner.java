// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.demo;

import java.util.UUID;

import javax.sql.DataSource;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Development-only demo organization (design 1.9.1, "개발 환경 전용 데모 데이터 초기화"). Runs only when
 * {@code ekl.demo.enabled=true}; it is off by default and must never be enabled in production.
 * Every demo account gets the password from {@code EKL_DEMO_PASSWORD}; there is no built-in password.
 */
@Component
@ConditionalOnProperty(name = "ekl.demo.enabled", havingValue = "true")
class DemoSeedRunner implements ApplicationRunner {
    static final UUID ORGANIZATION = UUID.fromString("90000000-0000-0000-0000-000000000001");
    private static final Logger LOGGER = LogManager.getLogger(DemoSeedRunner.class);
    private static final String[] ACCOUNTS = {
        "90000000-0000-0000-0000-000000000021", "90000000-0000-0000-0000-000000000022",
        "90000000-0000-0000-0000-000000000023", "90000000-0000-0000-0000-000000000024",
        "90000000-0000-0000-0000-000000000025",
    };
    private final JdbcClient jdbc;
    private final DataSource dataSource;
    private final TransactionTemplate transaction;
    private final PasswordEncoder passwords;
    private final String password;

    DemoSeedRunner(JdbcClient jdbc, DataSource dataSource, PlatformTransactionManager transactions,
                   PasswordEncoder passwords, @Value("${ekl.demo.password:}") String password) {
        if (password == null || password.length() < 8) {
            throw new IllegalStateException("EKL_DEMO_PASSWORD (8+ characters) is required when the demo is enabled");
        }
        this.jdbc = jdbc;
        this.dataSource = dataSource;
        this.transaction = new TransactionTemplate(transactions);
        this.passwords = passwords;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        transaction.executeWithoutResult(status -> {
            boolean exists = jdbc.sql("select exists (select 1 from iam.organizations where id = :id)")
                    .param("id", ORGANIZATION).query(Boolean.class).single();
            if (!exists) {
                new ResourceDatabasePopulator(new ClassPathResource("demo/demo-organization.sql")).populate(
                        org.springframework.jdbc.datasource.DataSourceUtils.getConnection(dataSource));
                LOGGER.info("Demo organization created");
            }
            new ResourceDatabasePopulator(new ClassPathResource("demo/demo-model-pipeline.sql")).populate(
                    org.springframework.jdbc.datasource.DataSourceUtils.getConnection(dataSource));
            var hash = passwords.encode(password);
            for (var account : ACCOUNTS) {
                jdbc.sql("""
                        insert into iam.account_credentials (account_id, credential_type, password_hash)
                        values (:account, 'LOCAL_PASSWORD', :hash)
                        on conflict (account_id, credential_type) do update set password_hash = excluded.password_hash
                        """).param("account", UUID.fromString(account)).param("hash", hash).update();
            }
        });
    }
}
