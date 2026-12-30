// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.issue.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.blo.IssueIntakeBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueIntakeServiceImpl implements IssueIntakeService {
    private final CurrentSession sessions;
    private final IssueIntakeBlo blo;

    IssueIntakeServiceImpl(IssueIntakeBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public CommandResult intake(RequestActor actor, String key, IntakeChange.Intake input) {
        return blo.intake(sessions.current(actor), key, input);
    }

    @Override
    @Transactional
    public CommandResult intakeSynthetic(RequestActor actor, String key, IntakeChange.Intake input) {
        return blo.intakeSynthetic(sessions.current(actor), key, input);
    }

    @Override
    @Transactional
    public IntakeChange.ImportResult importCsv(RequestActor actor, String key, UUID department, String csv) {
        return blo.importCsv(sessions.current(actor), key, department, csv);
    }

    @Override
    @Transactional
    public CommandResult triage(RequestActor actor, UUID id, String key, IntakeChange.Triage input) {
        return blo.triage(sessions.current(actor), id, key, input);
    }
}
