// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
package com.ekl.core.knowledge.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.knowledge.KnowledgeDraftEdit;
import com.ekl.core.knowledge.KnowledgeRetirement;

public interface KnowledgeCommandService {
    CommandResult editDraft(RequestActor actor, UUID id, UUID version, KnowledgeDraftEdit input);

    CommandResult addSource(RequestActor actor, UUID id, UUID version, com.ekl.core.knowledge.KnowledgeSourceChange input);

    CommandResult removeSource(RequestActor actor, UUID id, UUID version, UUID source, Long expectedVersion);

    CommandResult retire(RequestActor actor, UUID id, UUID version, KnowledgeRetirement input);
}
