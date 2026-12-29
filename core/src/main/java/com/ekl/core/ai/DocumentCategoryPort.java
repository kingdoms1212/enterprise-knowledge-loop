// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서 성격(카테고리) 제안을 로컬 LLM으로
package com.ekl.core.ai;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Document category served by the AI service. Core sends the title and the parsed text of one document version; the
 * AI service never searches and answers with one of {@link #CATEGORIES} and a short reason. Core keeps the answer as a
 * suggestion; only a person sets the document's category.
 */
public interface DocumentCategoryPort {
    Set<String> CATEGORIES = Set.of("POLICY", "PROCEDURE", "INCIDENT", "TECHNICAL", "NOTICE", "OTHER");
    Set<String> FLAGS = Set.of("INJECTION_SUSPECTED", "OUTPUT_BLOCKED");

    CategorySuggestion suggest(String promptVersionId, String title, String text);

    record CategorySuggestion(String mode, String model, @JsonProperty("prompt_version_id") String promptVersionId,
                      String category, String reason, List<String> flags) {
    }
}
