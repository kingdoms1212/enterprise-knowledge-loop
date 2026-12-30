// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.issue.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.page.CursorPage;
import com.ekl.core.issue.IssueWorkspace;

public interface IssueWorkspaceBlo {
    CursorPage<IssueWorkspace.Row> list(SessionContext session, String cursor, int limit);

    Optional<IssueWorkspace.Detail> find(SessionContext session, UUID id);

    Optional<IssueWorkspace.Raw> raw(SessionContext session, UUID id);

    /** Empty when the reader cannot read the issue itself. */
    Optional<List<IssueWorkspace.Similar>> similar(SessionContext session, UUID id);

    IssueWorkspace.Capabilities capabilities(SessionContext session);
}
