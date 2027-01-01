// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기(관문 없이, 사유·감사 기록)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S108] 2027-01-01 기본 규칙과 같은 @Transactional 지움(Service 인터페이스 경계 AOP가 get·list·find·count는 읽기 전용, 나머지는 쓰기로 검)
package com.ekl.core.retrieval.service;

import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.retrieval.PipelineManagement;

import com.ekl.core.retrieval.blo.PipelineManagementBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PipelineManagementServiceImpl implements PipelineManagementService {
    private final CurrentSession sessions;
    private final PipelineManagementBlo blo;

    PipelineManagementServiceImpl(PipelineManagementBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PipelineManagement.Overview overview(RequestActor actor) {
        return blo.overview(sessions.current(actor));
    }

    @Override
    public CommandResult change(RequestActor actor, UUID version, String key, boolean rollback, PipelineManagement.Switch body) {
        return blo.change(sessions.current(actor), version, key, rollback, body);
    }

    @Override
    public CommandResult changeTriage(RequestActor actor, String prompt, String key, boolean rollback,
                                      PipelineManagement.TriageSwitch body) {
        return blo.changeTriage(sessions.current(actor), prompt, key, rollback, body);
    }

    @Override
    public CommandResult useTriageRules(RequestActor actor, String key, PipelineManagement.RulesSwitch body) {
        return blo.useTriageRules(sessions.current(actor), key, body);
    }

    @Override
    public CommandResult setDuty(RequestActor actor, java.util.UUID department, String key,
                                 PipelineManagement.DutyChange body) {
        return blo.setDuty(sessions.current(actor), department, key, body);
    }

    @Override
    public CommandResult prepare(RequestActor actor, UUID version, String key) {
        return blo.prepare(sessions.current(actor), version, key);
    }
}
