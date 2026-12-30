// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.knowledge.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.knowledge.KnowledgeDraftEdit;
import com.ekl.core.knowledge.KnowledgeRetirement;

public interface KnowledgeCommandBlo {
    CommandResult editDraft(SessionContext session, UUID id, UUID version, KnowledgeDraftEdit input);

    CommandResult addSource(SessionContext session, UUID id, UUID version, com.ekl.core.knowledge.KnowledgeSourceChange input);

    CommandResult removeSource(SessionContext session, UUID id, UUID version, UUID source, Long expectedVersion);

    CommandResult retire(SessionContext session, UUID id, UUID version, KnowledgeRetirement input);
}
