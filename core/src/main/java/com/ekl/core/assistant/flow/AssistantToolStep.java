// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 AssistantBloImpl에서 도구 한 단계 실행을 옮김(동작 같음)
// [S108] 2027-01-01 도구 고르기·호출은 flow 패키지로(도구마다 Service 호출, 트랜잭션 밖에서 순서만)
package com.ekl.core.assistant.flow;

import com.ekl.core.assistant.AssistantRunProgress;
import com.ekl.core.assistant.AssistantTools;
import com.ekl.core.assistant.AssistantUsed;
import java.util.ArrayList;
import java.util.List;

import com.ekl.core.ai.AssistantPort;
import com.ekl.core.assistant.Assistant;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.framework.ratelimit.RateLimitedException;

import static com.ekl.core.assistant.AssistantText.*;

/** One read-only tool step as the runner: what the model sees next, and what the record shows. */
final class AssistantToolStep {
    private AssistantToolStep() {
    }

    static AssistantUsed use(AssistantRunProgress run, AssistantPort.Step step, AssistantTools tools) {
        long started = System.nanoTime();
        var argument = step.argument() == null ? null : cut(step.argument().strip(), 200);
        var found = new ArrayList<AssistantPort.Result>();
        var shown = new ArrayList<Assistant.Result>();
        String outcome = "OK";
        String stop = null;
        switch (step.tool()) {
            case "search" -> {
                if (argument == null || argument.isEmpty()) {
                    outcome = "INVALID_ARGUMENT";
                    break;
                }
                List<com.ekl.core.retrieval.DocumentQuery.Found> hits;
                try {
                    hits = tools.search(argument, SEARCH_LIMIT);
                } catch (RateLimitedException limited) {
                    outcome = "RATE_LIMITED";
                    stop = "RATE_LIMITED";
                    break;
                }
                if (hits == null) {
                    outcome = "PERMISSION_CHANGED";
                    stop = "POLICY_CHANGED";
                    break;
                }
                for (var hit : hits) {
                    var key = next(run, "s");
                    var result = new Assistant.Result(key, hit.type(), hit.resource(), cut(hit.title(), 300));
                    run.keys().put(key, result);
                    shown.add(result);
                    found.add(new AssistantPort.Result(key, hit.type(), result.title(), cut(hit.text(), RESULT_TEXT)));
                }
            }
            case "follow_relation" -> {
                var known = argument == null ? null : run.keys().get(argument);
                if (known == null || "ISSUE".equals(known.kind())) {
                    outcome = "INVALID_ARGUMENT";
                    break;
                }
                List<com.ekl.core.retrieval.DocumentQuery.Found> hits;
                try {
                    hits = tools.related(known.id(), known.title(), RELATED_LIMIT);
                } catch (RateLimitedException limited) {
                    outcome = "RATE_LIMITED";
                    stop = "RATE_LIMITED";
                    break;
                }
                if (hits == null) {
                    outcome = "PERMISSION_CHANGED";
                    stop = "POLICY_CHANGED";
                    break;
                }
                for (var hit : hits) {
                    var key = next(run, "s");
                    var result = new Assistant.Result(key, hit.type(), hit.resource(), cut(hit.title(), 300));
                    run.keys().put(key, result);
                    shown.add(result);
                    found.add(new AssistantPort.Result(key, hit.type(), result.title(), cut(hit.text(), RESULT_TEXT)));
                }
            }
            case "similar_issues" -> {
                var similar = tools.similar(run.issueId());
                if (similar.isEmpty()) {
                    outcome = "NOT_FOUND";
                    stop = "ISSUE_NOT_READABLE";
                    break;
                }
                for (var item : similar.get()) {
                    var key = next(run, "i");
                    var row = item.issue();
                    var result = new Assistant.Result(key, "ISSUE", row.id(), cut(row.title(), 300));
                    run.keys().put(key, result);
                    shown.add(result);
                    found.add(new AssistantPort.Result(key, "ISSUE", result.title(),
                            "상태: " + row.state() + (row.closeType() == null ? "" : ", 종결: " + row.closeType())
                                    + ", 비슷한 정도: " + item.level()));
                }
            }
            case "open_issue" -> {
                var known = argument == null ? null : run.keys().get(argument);
                if (known == null || !"ISSUE".equals(known.kind())) {
                    outcome = "INVALID_ARGUMENT";
                    break;
                }
                // Opened again as the runner: a permission revoked since the list was made hides it now.
                var detail = tools.open(known.id());
                if (detail.isEmpty()) {
                    outcome = "NOT_FOUND";
                    break;
                }
                shown.add(known);
                found.add(new AssistantPort.Result(known.key(), "ISSUE", known.title(), record(detail.get())));
            }
            default -> outcome = "INVALID_ARGUMENT";
        }
        if ("OK".equals(outcome) && found.isEmpty()) outcome = "EMPTY";
        var done = new AssistantPort.Done(run.steps() + 1, step.tool(), argument,
                "OK".equals(outcome) || "EMPTY".equals(outcome) || "NOT_FOUND".equals(outcome)
                        || "INVALID_ARGUMENT".equals(outcome) ? outcome : "NOT_FOUND", found);
        if (stop == null) run.history().add(done);
        return new AssistantUsed(done, shown, stop, millis(started));
    }

    /** A closed issue's own record for the model: what was decided and how it ended, cut to a short text. */
    static String record(IssueWorkspace.Detail detail) {
        var text = new StringBuilder();
        text.append("상태: ").append(detail.issue().state());
        if (detail.type() != null) text.append(", 유형: ").append(detail.type());
        if (detail.decision() != null) {
            text.append("\n결정: ").append(detail.decision().description());
            if (detail.decision().reason() != null) text.append("\n결정 이유: ").append(detail.decision().reason());
        }
        if (detail.outcome() != null && detail.outcome().summary() != null) {
            text.append("\n처리 결과: ").append(detail.outcome().summary());
        }
        if (detail.closeNote() != null) text.append("\n종결 메모: ").append(detail.closeNote());
        if (detail.cleanText() != null) text.append("\nVOC: ").append(detail.cleanText());
        return cut(text.toString(), RESULT_TEXT);
    }
}
