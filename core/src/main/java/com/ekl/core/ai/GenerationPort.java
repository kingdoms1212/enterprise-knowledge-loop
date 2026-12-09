// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
package com.ekl.core.ai;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

public interface GenerationPort {
    GeneratedAnswer generate(String question, List<String> context, Map<String, String> sourceMap, int tokenBudget,
                             String promptVersionId);

    /**
     * flags: NO_EVIDENCE (the model found no grounded answer or cited an unknown key), OUTPUT_BLOCKED (links or
     * images were removed from the answer), INJECTION_SUSPECTED (instructions found in the question or sources).
     */
    record GeneratedAnswer(String answer, @JsonProperty("citation_keys") List<String> citationKeys,
                           Usage usage, String mode, List<String> flags,
                           // [S058] 2026-12-09 답변에 적용된 보안 전제 버전(AI 서비스가 모든 생성에 붙이는 고정 규칙)
                           @JsonProperty("security_policy") String securityPolicy) {
    }

    record Usage(@JsonProperty("input_tokens") int inputTokens, @JsonProperty("output_tokens") int outputTokens) {
    }
}
