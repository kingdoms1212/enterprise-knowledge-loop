// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Spring Boot test setup shared by every Core integration test class (one cached context, one database). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = { "ekl.distribution.enabled=false", "ekl.voice.worker-enabled=false",
        "ekl.knowledge-draft.enabled=false", "ekl.knowledge-candidates.enabled=false",
        "ekl.no-reader.enabled=false", "ekl.policy-graph-check.enabled=false",
        // [S073] The AI draft runs in the scenario with a scripted model (ScriptedKnowledgeDraft).
        "ekl.knowledge-draft.prompt=knowledge-draft-v1",
        // [S074] The question limit stays on (Redis); the scenario empties one bucket itself to see the 429.
        "ekl.query-limit.capacity=10000",
        // [S076] The VOC assistant runs in the scenario with a scripted model (ScriptedAssistant).
        "ekl.assistant.enabled=true",
        // [S083] The assistant's follow_relation tool is off by default; the scenario checks it.
        "ekl.assistant.follow-relation=true" })
@Import({TestBeans.TransactionProbeService.class, TestBeans.DummyGenerationConfiguration.class,
        TestBeans.HeldEmbeddingConfiguration.class})
abstract class IntegrationTestBase extends FlowSupport {
    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> jdbcUrl("ekl"));
        registry.add("spring.datasource.username", () -> "ekl_app");
        registry.add("spring.datasource.password", () -> "test-app");
        registry.add("spring.flyway.user", () -> "ekl_owner");
        registry.add("spring.flyway.password", () -> "test-owner");
        registry.add("ekl.blob-root", () -> blobRoot.toString());
        registry.add("ekl.gate.lock-timeout", () -> "1s");
        TestRedis.register(registry);
        // [S070] Coordination through Redis as with several servers: generation slots, batch locks, worker marks.
        registry.add("ekl.cluster.enabled", () -> "true");
        registry.add("ekl.cluster.provider", () -> "redis");
        registry.add("ekl.cluster.node-id", () -> "core-test");
        // Every request checks the database, so tests that change rows directly see the effect at once.
        registry.add("ekl.session.recheck", () -> "0s");
    }
}
