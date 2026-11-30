// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.retrieval.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.retrieval.PipelineManagement;

public interface PipelineManagementDao {
    Optional<UUID> active(UUID organization);
    List<PipelineManagement.Version> versions();
    List<PipelineManagement.Run> runs(UUID organization);
    List<PipelineManagement.History> history(UUID organization);
    boolean hasGate(UUID organization, UUID version, UUID run);
    boolean wasActivated(UUID organization, UUID version);
    UUID switchTo(SessionContext session, UUID version, UUID previous, UUID run, String reason);
    void enqueueReindex(SessionContext session);
}
