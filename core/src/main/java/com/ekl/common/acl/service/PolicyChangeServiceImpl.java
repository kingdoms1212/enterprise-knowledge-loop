// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.common.acl.PolicyChange;

import com.ekl.common.acl.blo.PolicyChangeBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PolicyChangeServiceImpl implements PolicyChangeService {
    private final CurrentSession sessions;
    private final PolicyChangeBlo blo;

    PolicyChangeServiceImpl(PolicyChangeBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PolicyChange.View view(RequestActor actor, String kind, UUID id) {
        return blo.view(sessions.current(actor), kind, id);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PolicyChange.Preview preview(RequestActor actor, String kind, UUID id, PolicyChange.Edit edit) {
        return blo.preview(sessions.current(actor), kind, id, edit);
    }

    @Override
    @Transactional
    public PolicyChange.Result apply(RequestActor actor, String kind, UUID id, PolicyChange.Apply request) {
        return blo.apply(sessions.current(actor), kind, id, request);
    }

    @Override
    @Transactional
    public PolicyChange.Result move(RequestActor actor, String kind, UUID id, PolicyChange.Move request) {
        return blo.move(sessions.current(actor), kind, id, request);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<PolicyChange.Pending> pending(RequestActor actor) {
        return blo.pending(sessions.current(actor));
    }

    @Override
    @Transactional
    public PolicyChange.Pending decide(RequestActor actor, UUID id, PolicyChange.Decision input) {
        return blo.decide(sessions.current(actor), id, input);
    }
}
