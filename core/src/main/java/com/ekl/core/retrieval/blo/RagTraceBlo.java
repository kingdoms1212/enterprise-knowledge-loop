// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.retrieval.blo;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.RagTrace;

public interface RagTraceBlo {
    List<RagTrace.Summary> recent(SessionContext session, String status, Integer limit);
    RagTrace.Detail detail(SessionContext session, UUID id);
}
