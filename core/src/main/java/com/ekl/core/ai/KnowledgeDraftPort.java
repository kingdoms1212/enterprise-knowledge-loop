// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S073] 2026-12-28 종결된 이슈의 처리 결과로 지식 초안 원안을 로컬 LLM으로
package com.ekl.core.ai;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Knowledge draft served by the AI service. Core sends only the closed issue's own record (cleaned VOC, decision and
 * reason, outcome); the AI service never searches and answers with four sections. Core keeps the answer as the AI
 * original and lets a person edit the draft version made from it.
 */
public interface KnowledgeDraftPort {
    Draft draft(String promptVersionId, Material material);

    /** Every field is text; a part the issue does not have is empty. The outcome is never empty. */
    record Material(String title, @JsonProperty("voc_title") String vocTitle, String voc, String decision,
                    String reason, String outcome, String applicability, String limitations) {
    }

    record Sections(String problem, String solution, String conditions, String limitations) {
    }

    record Draft(String mode, String model, @JsonProperty("prompt_version_id") String promptVersionId, String title,
                 Sections sections, String body, List<String> flags) {
    }
}
