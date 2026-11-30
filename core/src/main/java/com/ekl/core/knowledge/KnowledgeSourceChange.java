package com.ekl.core.knowledge;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

/** Adds a published document version as a RELATED official source of a draft (design 6.3.1 공식 근거 선택). */
public record KnowledgeSourceChange(@JsonProperty("document_version_id") UUID documentVersion, String locator,
                                    @JsonProperty("expected_version") Long expectedVersion) {
}
