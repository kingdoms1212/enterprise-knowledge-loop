// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.knowledge.KnowledgeDraftEdit;
import com.ekl.core.knowledge.KnowledgeRetirement;
import com.ekl.core.knowledge.blo.KnowledgeCommandBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class KnowledgeCommandServiceImpl implements KnowledgeCommandService {
    private final CurrentSession sessions;
    private final KnowledgeCommandBlo blo;

    KnowledgeCommandServiceImpl(KnowledgeCommandBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public CommandResult editDraft(RequestActor actor, UUID id, UUID version, KnowledgeDraftEdit input) {
        return blo.editDraft(sessions.current(actor), id, version, input);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public CommandResult addSource(RequestActor actor, UUID id, UUID version,
                                   com.ekl.core.knowledge.KnowledgeSourceChange input) {
        return blo.addSource(sessions.current(actor), id, version, input);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public CommandResult removeSource(RequestActor actor, UUID id, UUID version, UUID source, Long expectedVersion) {
        return blo.removeSource(sessions.current(actor), id, version, source, expectedVersion);
    }

    @Override
    @Transactional
    public CommandResult retire(RequestActor actor, UUID id, UUID version, KnowledgeRetirement input) {
        return blo.retire(sessions.current(actor), id, version, input);
    }
}
