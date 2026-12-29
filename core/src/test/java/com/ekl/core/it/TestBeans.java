// [S060] 2026-12-09 Core 통합 시험을 공통 기반과 영역별 단계로 분리
package com.ekl.core.it;

import com.ekl.core.ai.GenerationPort;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Beans replaced or added for tests: a dummy generator and a transaction probe. */
final class TestBeans {
    private TestBeans() {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DummyGenerationConfiguration {
        /** [S074] An answer text a step sets for the next questions (links in the answer); null: "Dummy response". */
        static final java.util.concurrent.atomic.AtomicReference<String> ANSWER = new java.util.concurrent.atomic.AtomicReference<>();

        @Bean
        GenerationPort dummyGeneration() {
            return (question, context, sources, tokenBudget, promptVersion) -> new GenerationPort.GeneratedAnswer(
                    ANSWER.get() == null ? "Dummy response" : ANSWER.get(), sources.keySet().stream().limit(1).toList(),
                    new GenerationPort.Usage(0, 0), "DUMMY", List.of(), "security-test");
        }

        /** [S071] Triage model the scenario scripts (answers, failures, what it sees while it runs). */
        @Bean
        com.ekl.core.ai.ScriptedTriage scriptedTriage() {
            return new com.ekl.core.ai.ScriptedTriage();
        }

        /** [S076] VOC assistant model the scenario scripts step by step. */
        @Bean
        com.ekl.core.ai.ScriptedAssistant scriptedAssistant() {
            return new com.ekl.core.ai.ScriptedAssistant();
        }

        /** [S073] Knowledge draft model the scenario scripts. */
        @Bean
        com.ekl.core.ai.ScriptedKnowledgeDraft scriptedKnowledgeDraft() {
            return new com.ekl.core.ai.ScriptedKnowledgeDraft();
        }

        /** [S082] Document category model: a canary document reads as an incident record. */
        @Bean
        com.ekl.core.ai.DocumentCategoryPort dummyDocumentCategory() {
            return (prompt, title, text) -> new com.ekl.core.ai.DocumentCategoryPort.CategorySuggestion("DUMMY", null,
                    prompt, text.contains("canary") ? "INCIDENT" : "OTHER", "test reason", List.of());
        }

        /** [S061] Graph fixture: the document and the reviewed knowledge name one symptom, one more specifically. */
        @Bean
        com.ekl.core.ai.GraphExtractionPort dummyGraphExtraction() {
            return text -> new com.ekl.core.ai.GraphExtractionPort.ExtractedGraph("DUMMY",
                    text.contains("Reviewed summary")
                            ? List.of(new com.ekl.core.ai.GraphExtractionPort.Entity("SYMPTOM", "Canary symptom"))
                            : text.contains("contents canary")
                            ? List.of(new com.ekl.core.ai.GraphExtractionPort.Entity("SYMPTOM", "Graph canary symptom"))
                            : List.of(), List.of());
        }
    }

    /** [S069] Question embeddings a test can hold, to see what a question keeps while a model answers. */
    @TestConfiguration(proxyBeanMethods = false)
    static class HeldEmbeddingConfiguration {
        @Bean
        @org.springframework.context.annotation.Primary
        com.ekl.core.retrieval.TextEmbedding heldQueryEmbedding(
                org.springframework.beans.factory.ObjectProvider<com.ekl.core.ai.RetrievalModelPort> models) {
            return new com.ekl.core.retrieval.HeldQueryEmbedding(models);
        }
    }

    static class TransactionProbeService {
        private final JdbcTemplate jdbc;

        TransactionProbeService(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Transactional(readOnly = true)
        public String databaseReadOnlyMode() {
            return jdbc.queryForObject("show transaction_read_only", String.class);
        }

        @Transactional
        public void writeThenFail() throws ProbeFailure {
            jdbc.update("""
                    insert into ops.scheduled_locks (name, lock_until, locked_at, locked_by)
                    values ('transaction-probe', now(), now(), 'test')
                    """);
            throw new ProbeFailure();
        }
    }

    static class ProbeFailure extends Exception {
    }
}
