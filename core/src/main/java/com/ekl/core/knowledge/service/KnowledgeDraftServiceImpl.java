// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.core.knowledge.blo.KnowledgeDraftBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class KnowledgeDraftServiceImpl implements KnowledgeDraftService {
    private final CurrentSession sessions;
    private final KnowledgeDraftBlo blo;

    KnowledgeDraftServiceImpl(KnowledgeDraftBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public NewKnowledge.Created create(RequestActor actor, String key, NewKnowledge input) {
        return blo.create(sessions.current(actor), key, input);
    }

    @Override
    @Transactional
    public NewKnowledge.Created revise(RequestActor actor, java.util.UUID knowledge, java.util.UUID version) {
        return blo.revise(sessions.current(actor), knowledge, version);
    }
}
