// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.issue.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.page.CursorPage;
import com.ekl.core.issue.IssueWorkspace;

public interface IssueWorkspaceService {
    CursorPage<IssueWorkspace.Row> list(RequestActor actor, String cursor, int limit);

    Optional<IssueWorkspace.Detail> find(RequestActor actor, UUID id);

    Optional<IssueWorkspace.Raw> raw(RequestActor actor, UUID id);

    IssueWorkspace.Capabilities capabilities(RequestActor actor);

    Optional<List<IssueWorkspace.Similar>> similar(RequestActor actor, UUID id);
}
