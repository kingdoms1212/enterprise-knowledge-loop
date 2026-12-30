// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.job.blo;

import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.job.JobOperations;

public interface JobOperationsBlo {
    boolean available(SessionContext session);
    JobOperations.Dashboard dashboard(SessionContext session);
    JobOperations.Job find(SessionContext session, UUID id);
    CommandResult retry(SessionContext session, UUID id, String key, JobOperations.Retry request);
}
