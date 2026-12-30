// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession)
package com.ekl.core.issue.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.session.CurrentSession;
import com.ekl.common.support.CursorPage;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.core.issue.blo.IssueWorkspaceBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class IssueWorkspaceServiceImpl implements IssueWorkspaceService {
    private final CurrentSession sessions;
    private final IssueWorkspaceBlo blo;

    IssueWorkspaceServiceImpl(CurrentSession sessions, IssueWorkspaceBlo blo) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<IssueWorkspace.Row> list(RequestActor actor, String cursor, int limit) {
        return blo.list(session(actor), cursor, limit);
    }

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Optional<IssueWorkspace.Detail> find(RequestActor actor, UUID id) {
        return blo.find(session(actor), id);
    }

    @Override
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public Optional<IssueWorkspace.Raw> raw(RequestActor actor, UUID id) {
        return blo.raw(session(actor), id);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IssueWorkspace.Capabilities capabilities(RequestActor actor) {
        return blo.capabilities(session(actor));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<List<IssueWorkspace.Similar>> similar(RequestActor actor, UUID id) {
        return blo.similar(session(actor), id);
    }

    private SessionContext session(RequestActor actor) {
        return sessions.current(actor);
    }
}
