// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.job.service;

import java.util.UUID;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.support.CommandResult;
import com.ekl.core.job.JobOperations;

public interface JobOperationsService {
    boolean available(RequestActor actor);
    JobOperations.Dashboard dashboard(RequestActor actor);
    JobOperations.Job find(RequestActor actor, UUID id);
    CommandResult retry(RequestActor actor, UUID id, String key, JobOperations.Retry request);
}
