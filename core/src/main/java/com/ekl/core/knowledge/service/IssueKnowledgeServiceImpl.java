// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S073] 2026-12-28 AI 초안: 짧은 트랜잭션 사이에서 모델을 부른다
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.knowledge.service;

import java.util.UUID;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.session.RequestActor;
import com.ekl.core.knowledge.IssueKnowledge;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.blo.IssueKnowledgeBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class IssueKnowledgeServiceImpl implements IssueKnowledgeService {
    private final CurrentSession sessions;
    private final IssueKnowledgeBlo blo;
    private final TransactionTemplate transaction;

    IssueKnowledgeServiceImpl(IssueKnowledgeBlo blo, PlatformTransactionManager transactions, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** One transaction like the other commands; this Service opens its own (short-transaction Services never mix). */
    @Override
    public NewKnowledge.Created create(RequestActor actor, UUID issueId, String key, IssueKnowledge input) {
        return transaction.execute(status -> blo.create(sessions.current(actor), issueId, key, input));
    }

    /** A failure in a step rolls that step back and is recorded on the outbox event, which keeps its claim. */
    @Override
    public boolean processNext() {
        var request = transaction.execute(status -> blo.nextRequested()).orElse(null);
        if (request == null) return false;
        try {
            var work = transaction.execute(status -> blo.prepareRequested(request));
            if (work != null) {
                var outcome = blo.generate(work);
                transaction.executeWithoutResult(status -> blo.completeRequested(work, outcome));
            }
        } catch (RuntimeException failure) {
            var code = failure instanceof BusinessException status
                    ? "HTTP_" + status.status() : failure.getMessage();
            transaction.executeWithoutResult(status -> blo.failRequested(request.event(), code));
        }
        return true;
    }
}
