// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S071] 2026-12-28 VOC 분류 제안 시험용 모델: 시험이 답이나 실패를 정한다
package com.ekl.core.ai;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** A triage model a test scripts. Without a script it answers like the keyword rule with no department. */
public class ScriptedTriage implements TriagePort {
    public interface Script {
        Suggestion answer(String prompt, String title, String text, List<Candidate> departments, List<Candidate> references);
    }

    private final AtomicReference<Script> script = new AtomicReference<>();
    private volatile int calls;

    public void script(Script next) {
        script.set(next);
    }

    public int calls() {
        return calls;
    }

    public static Suggestion suggestion(String prompt, String type, String urgency, String primary, List<String> related,
                                        List<String> references, String reason, List<String> flags) {
        return new Suggestion("MODEL", "scripted-model", prompt, type, urgency, primary, related, references, reason, flags);
    }

    /** The failure the HTTP client reports for an unreachable AI service. */
    public static AiCallFailure unavailable() {
        return new AiCallFailure("AI_UNAVAILABLE", true);
    }

    @Override
    public Suggestion triage(String prompt, String title, String text, List<Candidate> departments,
                             List<Candidate> references) {
        calls++;
        var current = script.get();
        if (current != null) return current.answer(prompt, title, text, departments, references);
        return suggestion(prompt, "INQUIRY", "NORMAL", null, List.of(), List.of(), null, List.of());
    }
}
