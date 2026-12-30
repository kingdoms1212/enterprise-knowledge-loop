// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
package com.ekl.core.retrieval.service;

import java.util.List;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.retrieval.RagTrace;
import com.ekl.core.retrieval.blo.RagTraceBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RagTraceServiceImpl implements RagTraceService {
    private final RagTraceBlo blo;

    RagTraceServiceImpl(RagTraceBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RagTrace.Summary> recent(RequestActor actor, String status, Integer limit) {
        return blo.recent(actor, status, limit);
    }

    /** Writes an audit event for every view, so it is not read-only. */
    @Override
    @Transactional
    public RagTrace.Detail detail(RequestActor actor, UUID id) {
        return blo.detail(actor, id);
    }
}
