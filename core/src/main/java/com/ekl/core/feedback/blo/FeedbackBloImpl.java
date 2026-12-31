// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.feedback.blo;

import com.ekl.core.feedback.FeedbackRow;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.feedback.Feedback;
import com.ekl.core.feedback.dao.FeedbackDao;
import org.springframework.stereotype.Component;

/**
 * One feedback per person and target. The target must be something the person can see right now: their own query
 * answer, an issue they can read, or a knowledge version they can read. Nothing else is revealed: a target the person
 * cannot read answers 404 like a missing one.
 */
@Component
class FeedbackBloImpl implements FeedbackBlo {
    private static final Set<String> AI_RATINGS = Set.of("HELPFUL", "NOT_HELPFUL");
    /** Reason codes offered on screen. Free text goes to reason. */
    private static final Map<String, Set<String>> REASONS = Map.of(
            "ANSWER", Set.of("MISSING_SOURCE", "OUTDATED", "CONDITION_MISMATCH", "WRONG_SOURCE"),
            "CLASSIFICATION", Set.of("WRONG_CATEGORY", "WRONG_URGENCY", "WRONG_DEPARTMENT"),
            "KNOWLEDGE_DRAFT", Set.of("MISSING_INFO", "WRONG_SOURCE", "HALLUCINATION", "CONDITION_MISMATCH"),
            "KNOWLEDGE", Set.of("OUTDATED", "MISSING_INFO", "CONDITION_MISMATCH", "WRONG_SOURCE"));
    private final FeedbackDao dao;
    private final AuthorizationBlo authorization;

    FeedbackBloImpl(FeedbackDao dao, AuthorizationBlo authorization) {
        this.dao = dao;
        this.authorization = authorization;
    }

    @Override
    public Feedback.Result submit(SessionContext session, Feedback.Submit input) {
        var row = row(input);
        switch (input.target()) {
            case "ANSWER" -> {
                if (!dao.ownRequest(session.organizationId(), input.ragRequestId(), session.accountId())) notFound();
            }
            case "CLASSIFICATION" -> requireRead(session, input.issueId(), "ISSUE");
            default -> requireRead(session, input.knowledgeVersionId(), "KNOWLEDGE_VERSION");
        }
        var existing = dao.existing(session.accountId(), row);
        return existing.map(id -> new Feedback.Result(id, false))
                .orElseGet(() -> new Feedback.Result(dao.insert(session.accountId(), row), true));
    }

    private FeedbackRow row(Feedback.Submit input) {
        if (input == null || input.target() == null || !REASONS.containsKey(input.target())) invalid();
        var target = input.target();
        int subjects = (input.ragRequestId() == null ? 0 : 1) + (input.issueId() == null ? 0 : 1)
                + (input.knowledgeVersionId() == null ? 0 : 1);
        UUID subject = switch (target) {
            case "ANSWER" -> input.ragRequestId();
            case "CLASSIFICATION" -> input.issueId();
            default -> input.knowledgeVersionId();
        };
        if (subjects != 1 || subject == null) invalid();
        boolean improvement = "KNOWLEDGE".equals(target);
        if (improvement ? !"NEEDS_IMPROVEMENT".equals(input.rating()) : !AI_RATINGS.contains(input.rating())) invalid();
        var code = input.reasonCode();
        if (code != null && !REASONS.get(target).contains(code)) invalid();
        if (code != null && "HELPFUL".equals(input.rating())) invalid();
        var reason = input.reason() == null || input.reason().isBlank() ? null : input.reason().strip();
        if (reason != null && reason.length() > 1000) invalid();
        if (improvement && code == null && reason == null) invalid();
        return new FeedbackRow(improvement ? null : target, input.ragRequestId(), input.issueId(),
                input.knowledgeVersionId(), input.rating(), code, reason);
    }

    private void requireRead(SessionContext session, UUID id, String type) {
        var access = authorization.checkRead(session, id, type);
        if (!access.allowed() || access.emergency()) notFound();
    }

    private static void invalid() {
        throw new UnprocessableException();
    }

    private static void notFound() {
        throw new NotFoundException();
    }
}
