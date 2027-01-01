// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.retrieval.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.RagTrace;
import com.ekl.core.retrieval.blo.RagTraceBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RagTraceServiceImpl implements RagTraceService {
    private final CurrentSession sessions;
    private final RagTraceBlo blo;

    RagTraceServiceImpl(RagTraceBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RagTrace.Summary> recent(RequestActor actor, String status, Integer limit) {
        return blo.recent(sessions.current(actor), status, limit);
    }

    /** Writes an audit event for every view, so it is not read-only. */
    @Override
    public RagTrace.Detail detail(RequestActor actor, UUID id) {
        return blo.detail(sessions.current(actor), id);
    }
}
