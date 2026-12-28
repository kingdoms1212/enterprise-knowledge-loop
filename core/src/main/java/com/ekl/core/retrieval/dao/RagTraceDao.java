// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
package com.ekl.core.retrieval.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.core.retrieval.RagTrace;

public interface RagTraceDao {
    List<RagTrace.Summary> recent(UUID organization, String status, int limit);
    Optional<RagTrace.Detail> find(UUID organization, UUID id);
    List<RagTrace.StoredSource> sources(UUID request);
    List<RagTrace.StoredPath> paths(UUID request);
    void audit(UUID organization, UUID actor, UUID request);
}
