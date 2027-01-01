// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S074] 2026-12-28 사용자별 질의 횟수 제한: DB·모델에 닿기 전에 Redis 토큰 버킷으로
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구: 질의와 같은 단계·횟수 제한, 생성 없이
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
// [S090] 2026-12-30 세션은 Service 입구에서: 시작 단계의 잠금·세션, 재확인용 SessionCheck를 BLO에 넘김
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S108] 2027-01-01 TransactionTemplate 흐름은 DocumentQueryFlow로, 단계마다 선언적 트랜잭션(READ_COMMITTED, 전과 같음)
package com.ekl.core.retrieval.service;

import java.util.List;
import java.util.UUID;

import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.retrieval.DocumentQuery.Found;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQueryState;
import com.ekl.core.retrieval.blo.DocumentQueryBlo;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionCheck;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class DocumentQueryServiceImpl implements DocumentQueryService {
    private final DocumentQueryBlo blo;
    private final CurrentSession sessions;
    private final CommandBlo commands;

    DocumentQueryServiceImpl(DocumentQueryBlo blo, CurrentSession sessions, CommandBlo commands) {
        this.blo = blo;
        this.sessions = sessions;
        this.commands = commands;
    }

    /**
     * The question is checked first (400), then the organization's query lock is taken with the session the request
     * carried (or the stored one), and the session is read again under the lock, as before the split.
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DocumentQueryState start(RequestActor actor, Request request) {
        var state = blo.open(request);
        var entry = actor.context() != null ? actor.context() : sessions.current(actor);
        commands.lockOrganizationForQuery(entry.organizationId());
        blo.start(state, sessions.current(actor));
        return state;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void retrieve(RequestActor actor, DocumentQueryState state) {
        blo.retrieve(state, recheck(actor));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Prepared select(RequestActor actor, DocumentQueryState state, boolean retry) {
        return blo.select(state, retry, recheck(actor));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Response finish(RequestActor actor, Prepared prepared, Generation generated) {
        return blo.finish(prepared, generated, recheck(actor));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<Found> found(RequestActor actor, DocumentQueryState state) {
        return blo.found(state, recheck(actor));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<Found> related(RequestActor actor, UUID resource, String title, int limit) {
        return blo.related(sessions.current(actor), resource, title, limit, recheck(actor));
    }

    /** The session as it is when a phase checks permissions again (read at that moment, as often as before). */
    private SessionCheck recheck(RequestActor actor) {
        return () -> sessions.current(actor.sessionId(), actor.accountId());
    }
}
