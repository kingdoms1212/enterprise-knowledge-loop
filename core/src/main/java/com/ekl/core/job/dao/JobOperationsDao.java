// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.job.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.job.JobOperations;

public interface JobOperationsDao {
    List<JobOperations.Job> recent(UUID organization);
    Optional<JobOperations.Job> find(UUID organization, UUID id, boolean lock);
    List<JobOperations.Distribution> distributions(UUID organization);
    boolean resetSource(JobOperations.Job job);
    void requeue(SessionContext session, UUID id, String reason);
}
