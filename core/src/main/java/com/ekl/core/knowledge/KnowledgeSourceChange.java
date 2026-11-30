// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
package com.ekl.core.knowledge;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.UUID;

/** Adds a published document version as a RELATED official source of a draft (design 6.3.1 공식 근거 선택). */
public record KnowledgeSourceChange(@JsonProperty("document_version_id") UUID documentVersion, String locator,
                                    @JsonProperty("expected_version") Long expectedVersion) {
}
