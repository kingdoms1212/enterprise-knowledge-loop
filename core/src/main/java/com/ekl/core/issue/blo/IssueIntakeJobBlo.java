// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 정제(트랜잭션) → 모델 분류 제안(트랜잭션 밖) → 결과 저장(트랜잭션) 세 단계로
package com.ekl.core.issue.blo;

import com.ekl.core.issue.IssueIntakeJobReference;
import com.ekl.core.issue.IssueIntakeJobInput;
import com.ekl.core.issue.IssueIntakeJobPrepared;
import com.ekl.core.issue.IssueIntakeJobDepartment;
import java.util.List;
import java.util.Optional;

import com.ekl.core.ai.TriagePort;
import com.ekl.core.issue.dao.IssueIntakeJobDao;

/**
 * VOC intake job in three steps. {@link #prepare} and {@link #complete} each run in their own short transaction;
 * {@link #suggest} calls the model with no transaction, connection or lock held.
 */
public interface IssueIntakeJobBlo {
    /** Empty: no job. A job finished in this step (quarantined, rule only, input gone) gives {@code work} null. */
    Optional<IssueIntakeJobPrepared> prepare();

    Outcome suggest(Work work);

    void complete(Work work, Outcome outcome);


    /** Type, urgency and main department by the keyword rule: what a person sees when no model answered. */
    record RuleSuggestion(String type, String urgency, java.util.UUID department) {
    }

    record Work(com.ekl.common.support.OutboxLease event, IssueIntakeJobInput input, String title, String body,
                RuleSuggestion rule, String prompt, List<IssueIntakeJobDepartment> departments,
                List<IssueIntakeJobReference> references) {
    }

    /** Either the model's suggestion or why there is none. */
    record Outcome(TriagePort.Suggestion suggestion, String errorCode, boolean retryable) {
    }
}
