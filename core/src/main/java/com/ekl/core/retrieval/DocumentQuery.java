package com.ekl.core.retrieval;

import java.util.List;
import java.util.UUID;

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
                         @JsonProperty("knowledge_version_id") UUID knowledgeVersionId) {
    }

    public record Hit(UUID chunk, UUID revision, UUID resource, String type, UUID version, UUID acl, long policyRevision,
                      int versionNumber, String title, Integer page, Integer paragraph, String text, float rank, boolean vectorReady) {
        public Source source(String key) {
            boolean document = "DOCUMENT".equals(type);
            return new Source(key, document ? resource : null, document ? version : null,
                    versionNumber, title, page, paragraph, document ? null : version);
        }
    }

    public record Pipeline(UUID id, long epoch, DevelopmentEmbedding.Model model) {
    }
}
