// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S107] 2027-01-01 이슈 객체별 Service 하나로(IssueService·IssueService를 묶음), 기본 조회는 BaseService
package com.ekl.core.issue.service;

import com.ekl.core.issue.IssueChange;
import com.ekl.core.issue.IssueSummary;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.core.issue.TriagedIssue;
import com.ekl.core.issue.blo.IssueBlo;
import com.ekl.core.issue.blo.IssueCommandBlo;
import com.ekl.core.issue.blo.IssueWorkspaceBlo;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.page.CursorPage;
import com.ekl.framework.service.BaseServiceImpl;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueServiceImpl extends BaseServiceImpl<IssueSummary, IssueBlo> implements IssueService {
    private final IssueWorkspaceBlo workspace;
    private final IssueCommandBlo commands;

    IssueServiceImpl(CurrentSession sessions, IssueBlo blo, IssueWorkspaceBlo workspace, IssueCommandBlo commands) {
        super(sessions, blo);
        this.workspace = workspace;
        this.commands = commands;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<IssueWorkspace.Row> list(RequestActor actor, String cursor, int limit) {
        return workspace.list(session(actor), cursor, limit);
    }

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Optional<IssueWorkspace.Detail> find(RequestActor actor, UUID id) {
        return workspace.find(session(actor), id);
    }

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Optional<IssueWorkspace.Raw> raw(RequestActor actor, UUID id) {
        return workspace.raw(session(actor), id);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueWorkspace.Capabilities capabilities(RequestActor actor) {
        return workspace.capabilities(session(actor));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<List<IssueWorkspace.Similar>> similar(RequestActor actor, UUID id) {
        return workspace.similar(session(actor), id);
    }

    @Override
    @Transactional
    public CommandResult addLink(RequestActor actor, UUID id, IssueChange.Link input) {
        return commands.addLink(session(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult removeLink(RequestActor actor, UUID id, UUID link, IssueChange.LinkRemoval input) {
        return commands.removeLink(session(actor), id, link, input);
    }

    @Override
    @Transactional
    public CommandResult closeDuplicate(RequestActor actor, UUID id, String key, IssueChange.Duplicate input) {
        return commands.closeDuplicate(session(actor), id, key, input);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueChange.HandlerOptions handlerOptions(RequestActor actor, UUID id) {
        return commands.handlerOptions(session(actor), id);
    }

    @Override
    @Transactional
    public CommandResult changeHandler(RequestActor actor, UUID id, IssueChange.Handler input) {
        return commands.changeHandler(session(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult setKnowledge(RequestActor actor, UUID id, IssueChange.KnowledgeSetting input) {
        return commands.setKnowledge(session(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult decide(RequestActor actor, UUID id, IssueChange.Decide input) {
        return commands.decide(session(actor), id, input);
    }

    @Override
    @Transactional
    public CommandResult close(RequestActor actor, UUID id, String key, IssueChange.Close input) {
        return commands.close(session(actor), id, key, input);
    }
}
