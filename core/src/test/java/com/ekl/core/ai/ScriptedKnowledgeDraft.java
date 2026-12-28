// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S073] 2026-12-28 지식 초안 원안 시험용 모델: 시험이 답이나 실패를 정한다
package com.ekl.core.ai;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** A draft model a test scripts. Without a script it rewrites nothing: the sections are the material. */
public class ScriptedKnowledgeDraft implements KnowledgeDraftPort {
    public interface Script {
        Draft answer(String prompt, Material material);
    }

    private final AtomicReference<Script> script = new AtomicReference<>();
    private volatile int calls;

    public void script(Script next) {
        script.set(next);
    }

    public int calls() {
        return calls;
    }

    public static Draft draft(String prompt, String title, String problem, String solution, String conditions,
                              String limitations) {
        return new Draft("MODEL", "scripted-model", prompt, title, new Sections(problem, solution, conditions, limitations),
                "", List.of());
    }

    /** The failure the HTTP client reports for an answer it cannot use (not retried). */
    public static AiCallFailure invalid() {
        return new AiCallFailure("AI_INVALID_RESPONSE", false);
    }

    @Override
    public Draft draft(String prompt, Material material) {
        calls++;
        var current = script.get();
        if (current != null) return current.answer(prompt, material);
        return draft(prompt, material.title(), material.voc(), material.outcome(), material.applicability(),
                material.limitations());
    }
}
