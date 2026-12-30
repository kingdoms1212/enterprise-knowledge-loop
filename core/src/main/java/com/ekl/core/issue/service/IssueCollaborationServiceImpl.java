// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
package com.ekl.core.issue.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.issue.IssueCollaboration;
import com.ekl.core.issue.blo.IssueCollaborationBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueCollaborationServiceImpl implements IssueCollaborationService {
    private final IssueCollaborationBlo blo;

    IssueCollaborationServiceImpl(IssueCollaborationBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueCollaboration.Tasks forIssue(RequestActor actor, UUID issueId) {
        return blo.forIssue(actor, issueId);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<IssueCollaboration.Task> received(RequestActor actor) {
        return blo.received(actor);
    }

    @Override
    @Transactional
    public CommandResult request(RequestActor actor, UUID issueId, String key, IssueCollaboration.Request input) {
        return blo.request(actor, issueId, key, input);
    }

    @Override
    @Transactional
    public CommandResult transition(RequestActor actor, UUID taskId, String command, IssueCollaboration.Transition input) {
        return blo.transition(actor, taskId, command, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueCollaboration.Records records(RequestActor actor, UUID taskId) {
        return blo.records(actor, taskId);
    }

    @Override
    @Transactional
    public UUID opinion(RequestActor actor, UUID taskId, IssueCollaboration.Opinion input) {
        return blo.opinion(actor, taskId, input);
    }

    @Override
    @Transactional
    public UUID action(RequestActor actor, UUID taskId, IssueCollaboration.Action input) {
        return blo.action(actor, taskId, input);
    }

    @Override
    @Transactional
    public UUID reference(RequestActor actor, UUID taskId, IssueCollaboration.Reference input) {
        return blo.reference(actor, taskId, input);
    }
}
