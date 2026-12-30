// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기(관문 없이, 사유·감사 기록)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.retrieval.blo;

import java.util.UUID;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.retrieval.PipelineManagement;

public interface PipelineManagementBlo {
    PipelineManagement.Overview overview(SessionContext session);
    CommandResult change(SessionContext session, UUID version, String key, boolean rollback, PipelineManagement.Switch body);
    /** Builds an index with a pipeline version next to the active one, so it can be evaluated before a switch. */
    CommandResult prepare(SessionContext session, UUID version, String key);
    /** Activates a triage prompt with a HOLDOUT CLASSIFY PASS run of it, or rolls back to one activated before. */
    CommandResult changeTriage(SessionContext session, String prompt, String key, boolean rollback, PipelineManagement.TriageSwitch body);
    /** Turns the active triage prompt off: intake uses the keyword rule only. No gate; a reason is required. */
    CommandResult useTriageRules(SessionContext session, String key, PipelineManagement.RulesSwitch body);
    /** Sets what a department does for the triage prompt (an empty duty clears it). */
    CommandResult setDuty(SessionContext session, java.util.UUID department, String key, PipelineManagement.DutyChange body);
}
