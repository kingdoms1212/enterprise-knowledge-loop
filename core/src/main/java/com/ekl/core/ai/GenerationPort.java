// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
package com.ekl.core.ai;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

public interface GenerationPort {
    GeneratedAnswer generate(List<String> context, Map<String, String> sourceMap, int tokenBudget,
                             String promptVersionId);

    record GeneratedAnswer(String answer, @JsonProperty("citation_keys") List<String> citationKeys,
                           Usage usage, String mode) {
    }

    record Usage(@JsonProperty("input_tokens") int inputTokens, @JsonProperty("output_tokens") int outputTokens) {
    }
}
