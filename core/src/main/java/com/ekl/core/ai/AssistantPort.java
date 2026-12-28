// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미: AI 서비스는 다음 한 단계만 답하고, 반복과 도구 실행은 Core가 한다
package com.ekl.core.ai;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One step of the VOC assistant. Core sends the cleaned VOC, the tools and proposal kinds it allows for this run, the
 * steps so far (tool results already filtered by the runner's own permissions, under keys Core made) and how many
 * steps are left. The AI service answers with one tool request or one final proposal; it never calls Core back.
 */
public interface AssistantPort {
    Step step(String promptVersionId, Material material);

    record Material(@JsonProperty("voc_title") String vocTitle, String voc, List<String> tools, List<String> kinds,
                    List<TriagePort.Candidate> departments, List<Done> history,
                    @JsonProperty("remaining_steps") int remainingSteps) {
    }

    /** A step already run. argument is null for a tool that takes none. */
    record Done(int step, String tool, @JsonInclude(JsonInclude.Include.ALWAYS) String argument, String outcome,
                List<Result> results) {
    }

    /** A result the model may cite: key s1… for search hits, i1… for issues. text is cut to what the model needs. */
    record Result(String key, String kind, String title, String text) {
    }

    record Step(String mode, String model, @JsonProperty("prompt_version_id") String promptVersionId, String action,
                String tool, String argument, Proposal proposal, List<String> flags) {
    }

    record Proposal(String kind, String decision, String reason, String type, String urgency, String department,
                    List<String> evidence) {
    }
}
