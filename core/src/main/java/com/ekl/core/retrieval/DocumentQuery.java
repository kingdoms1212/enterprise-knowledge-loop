// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구 결과
package com.ekl.core.retrieval;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.ai.GenerationPort;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class DocumentQuery {
    private DocumentQuery() {
    }

    public record Request(String question, @JsonProperty("top_k") Integer topK, @JsonProperty("issue_id") UUID issueId) {
    }

    public record Response(@JsonProperty("request_id") UUID requestId, String status,
                           @JsonProperty("outcome_reason") String outcomeReason, boolean degraded,
                           @JsonProperty("generation_mode") String generationMode, String answer, List<Source> sources) {
    }

    public record Source(@JsonProperty("citation_key") String citationKey,
                         @JsonProperty("document_id") UUID documentId,
                         @JsonProperty("document_version_id") UUID versionId,
                         @JsonProperty("version_number") int versionNumber,
                         String title, Integer page, Integer paragraph,
                         @JsonProperty("knowledge_version_id") UUID knowledgeVersionId,
                         @JsonProperty("evidence_path") EvidencePath evidencePath) {
    }

    /**
     * [S077] How a source found through the knowledge graph is tied to the question: the search hit it started from
     * (seed), the concept that hit names (via), the relations followed, and the concept this source names (reached).
     * Every part comes from resources that passed the asker's search filter for this question.
     */
    public record EvidencePath(@JsonProperty("seed_title") String seedTitle, String via,
                               List<String> relations, String reached) {
    }

    /** [S077] The graph walk behind one graph hit, by id; names are kept only for the asker's answer. */
    public record GraphPath(UUID seedRevision, String seedTitle, UUID via, String viaName, List<UUID> relations,
                            List<String> relationTypes, UUID reached, String reachedName) {
        public EvidencePath view() {
            return new EvidencePath(seedTitle, viaName, relationTypes, reachedName);
        }
    }

    public record Hit(UUID chunk, UUID revision, UUID resource, String type, UUID version, UUID acl, long policyRevision,
                      int versionNumber, String title, Integer page, Integer paragraph, String text, float rank, boolean vectorReady,
                      Integer keywordRank, Integer vectorRank, Integer graphHops, String graphLink, GraphPath path) {
        /**
         * [S061] Found by following the knowledge graph from a search hit (graphHops: 1 = shares an entity).
         * [S062] graphLink names how it is linked ("seed title → entity"), for the reranker only. Both names come from
         * resources that passed the same search filter; the link is never sent to the LLM or recorded.
         */
        public boolean fromGraph() {
            return graphHops != null;
        }

        public Source source(String key) {
            boolean document = "DOCUMENT".equals(type);
            return new Source(key, document ? resource : null, document ? version : null,
                    versionNumber, title, page, paragraph, document ? null : version, path == null ? null : path.view());
        }
    }

    /**
     * What one question did, stage by stage, for the search trace screen. Holds no question or chunk text: only
     * timings, counts, model scores and generation flags.
     */
    public static final class Trace {
        private final Map<String, Integer> stageMs = new LinkedHashMap<>();
        private long mark = System.nanoTime();
        private int filterAcls;
        private List<Hit> reranked = List.of();
        private Map<UUID, Double> rerankScores = Map.of();
        private String generationMode;
        private String securityPolicy;
        private List<String> flags = List.of();
        private GenerationPort.Usage usage;

        /** Closes the stage that just ran and starts timing the next one. */
        public void stage(String name) {
            long now = System.nanoTime();
            stageMs.put(name, (int) Math.min(Integer.MAX_VALUE, (now - mark) / 1_000_000));
            mark = now;
        }

        public void filter(int aclCount) {
            this.filterAcls = aclCount;
        }

        public void reranked(List<Hit> hits, Map<UUID, Double> scores) {
            this.reranked = List.copyOf(hits);
            this.rerankScores = Map.copyOf(scores);
        }

        public void generated(String mode, List<String> flags, GenerationPort.Usage usage, String securityPolicy) {
            this.securityPolicy = securityPolicy;
            this.generationMode = mode;
            this.flags = flags == null ? List.of() : List.copyOf(flags);
            this.usage = usage;
        }

        public Map<String, Integer> stageMs() { return stageMs; }
        public int filterAcls() { return filterAcls; }
        public List<Hit> reranked() { return reranked; }
        public Map<UUID, Double> rerankScores() { return rerankScores; }
        public String generationMode() { return generationMode; }
        public String securityPolicy() { return securityPolicy; }
        public List<String> flags() { return flags; }
        public GenerationPort.Usage usage() { return usage; }
    }

    /** reranker: model name served by the AI service, or null to use the rule-based order. */
    /** keyword: how the pipeline builds its keyword index ("kiwi" = Kiwi morphemes, otherwise the chunk text). */
    /**
     * [S076] A search hit for the VOC assistant: what the runner may read now, without generation. text is the chunk
     * text, which the assistant cuts before it goes to the model.
     */
    public record Found(UUID resource, String type, UUID version, String title, String text) {
    }

    /** [S080] prompt: the answer prompt this pipeline version was registered (and gated) with. */
    public record Pipeline(UUID id, long epoch, EmbeddingModel model, String reranker, String keyword, String prompt) {
        public boolean kiwi() {
            return "kiwi".equals(keyword);
        }
    }

    /**
     * A question after retrieval and ordering, held between the locked search transaction and the locked finishing
     * transaction while the model writes the answer with no lock or connection. early is the response when no answer
     * is generated (no evidence, permission changed, no pipeline); otherwise sent maps citation keys to the chunks
     * that leave Core for the model.
     */
    public record Prepared(UUID id, long started, SessionContext session, Pipeline pipeline, UUID issueId,
                           String question, List<Hit> retrieved, Map<String, Hit> sent, String config, boolean degraded,
                           boolean allFiltered, Trace trace, Response early) {
    }

    /** The model's answer, or the failure code when the call failed (AI_TIMEOUT, AI_INVALID_RESPONSE, ...). */
    public record Generation(GenerationPort.GeneratedAnswer answer, String failure) {
    }

    /** What Core would have delivered for one evaluation question: status, reason, answer text and model flags. */
    public record Probe(String status, String reason, String answer, List<String> flags) {
    }

    /** Retrieved candidates and the final top-k order of one evaluation question. */
    public record Ranked(List<Hit> retrieved, List<Hit> ranked, String config, boolean degraded) {
    }
}
