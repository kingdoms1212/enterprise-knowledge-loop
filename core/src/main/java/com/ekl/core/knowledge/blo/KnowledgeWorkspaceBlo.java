// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.knowledge.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.common.support.CursorPage;
import com.ekl.core.knowledge.KnowledgeWorkspace;

public interface KnowledgeWorkspaceBlo {
    CursorPage<KnowledgeWorkspace.Row> drafts(SessionContext session, String cursor, int limit);
    CursorPage<KnowledgeWorkspace.Row> reviews(SessionContext session, String cursor, int limit);

    KnowledgeWorkspace.Detail detail(SessionContext session, UUID version);
}
