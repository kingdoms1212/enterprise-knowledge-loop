// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
package com.ekl.core.retrieval.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.RagTrace;

public interface RagTraceService {
    List<RagTrace.Summary> recent(RequestActor actor, String status, Integer limit);
    RagTrace.Detail detail(RequestActor actor, UUID id);
}
