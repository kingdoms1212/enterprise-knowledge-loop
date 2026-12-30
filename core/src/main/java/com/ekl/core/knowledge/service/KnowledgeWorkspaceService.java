// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
package com.ekl.core.knowledge.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.support.CursorPage;
import com.ekl.core.knowledge.KnowledgeWorkspace;

public interface KnowledgeWorkspaceService {
    CursorPage<KnowledgeWorkspace.Row> drafts(RequestActor actor, String cursor, int limit);
    CursorPage<KnowledgeWorkspace.Row> reviews(RequestActor actor, String cursor, int limit);

    KnowledgeWorkspace.Detail detail(RequestActor actor, UUID version);
}
