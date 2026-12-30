// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구
// [S083] 2026-12-30 도우미 관계 따라가기 도구(follow_relation)
// [S090] 2026-12-30 도우미 검색 통로는 AssistantService가 질의 BLO 단계로 직접 조합(Service끼리 부르지 않음)
package com.ekl.core.retrieval.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.DocumentQuery.Request;
import com.ekl.core.retrieval.DocumentQuery.Response;

public interface DocumentQueryService {
    Response query(RequestActor actor, Request request);

}
