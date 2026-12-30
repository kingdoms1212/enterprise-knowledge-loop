// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.issue.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.blo.IssueCollaborationBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueCollaborationServiceImpl implements IssueCollaborationService {
    private final CurrentSession sessions;
    private final IssueCollaborationBlo blo;

    IssueCollaborationServiceImpl(IssueCollaborationBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueCollaboration.Tasks forIssue(RequestActor actor, UUID issueId) {
        return blo.forIssue(sessions.current(actor), issueId);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<IssueCollaboration.Task> received(RequestActor actor) {
        return blo.received(sessions.current(actor));
    }

    @Override
    @Transactional
    public CommandResult request(RequestActor actor, UUID issueId, String key, IssueCollaboration.Request input) {
        return blo.request(sessions.current(actor), issueId, key, input);
    }

    @Override
    @Transactional
    public CommandResult transition(RequestActor actor, UUID taskId, String command, IssueCollaboration.Transition input) {
        return blo.transition(sessions.current(actor), taskId, command, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueCollaboration.Records records(RequestActor actor, UUID taskId) {
        return blo.records(sessions.current(actor), taskId);
    }

    @Override
    @Transactional
    public UUID opinion(RequestActor actor, UUID taskId, IssueCollaboration.Opinion input) {
        return blo.opinion(sessions.current(actor), taskId, input);
    }

    @Override
    @Transactional
    public UUID action(RequestActor actor, UUID taskId, IssueCollaboration.Action input) {
        return blo.action(sessions.current(actor), taskId, input);
    }

    @Override
    @Transactional
    public UUID reference(RequestActor actor, UUID taskId, IssueCollaboration.Reference input) {
        return blo.reference(sessions.current(actor), taskId, input);
    }
}
