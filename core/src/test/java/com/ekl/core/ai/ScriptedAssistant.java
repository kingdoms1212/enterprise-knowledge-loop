// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S076] 2026-12-28 VOC 처리 도우미 시험용 모델: 시험이 단계마다 답이나 실패를 정한다
package com.ekl.core.ai;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** An assistant model a test scripts. Without a script it ends at once with no proposal. */
public class ScriptedAssistant implements AssistantPort {
    public interface Script {
        Step answer(String prompt, Material material);
    }

    private final AtomicReference<Script> script = new AtomicReference<>();

    public void script(Script next) {
        script.set(next);
    }

    public static Step tool(String prompt, String tool, String argument) {
        return new Step("MODEL", "scripted-model", prompt, "TOOL", tool, argument, null, List.of());
    }

    public static Step propose(String prompt, Proposal proposal) {
        return new Step("MODEL", "scripted-model", prompt, "FINAL", null, null, proposal, List.of());
    }

    @Override
    public Step step(String prompt, Material material) {
        var current = script.get();
        if (current != null) return current.answer(prompt, material);
        return propose(prompt, new Proposal(null, "", "", null, null, null, List.of()));
    }
}
