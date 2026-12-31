// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S071] 2026-12-28 정제(트랜잭션) → 모델 분류 제안(트랜잭션 밖) → 결과 저장(트랜잭션) 세 단계로
// [S108] 2027-01-01 모델 호출은 flow로(IssueIntakeJobFlow), 여기는 준비(트랜잭션)와 저장(트랜잭션)만
package com.ekl.core.issue.blo;

import java.util.Optional;

import com.ekl.core.issue.IssueIntakeJobOutcome;
import com.ekl.core.issue.IssueIntakeJobPrepared;
import com.ekl.core.issue.IssueIntakeJobWork;

/**
 * VOC intake job, the two database steps. {@link #prepare} and {@link #complete} each run in their own short
 * transaction; the model call between them is the flow's (IssueIntakeJobFlow), with no transaction, connection or
 * lock held.
 */
public interface IssueIntakeJobBlo {
    /** Empty: no job. A job finished in this step (quarantined, rule only, input gone) gives {@code work} null. */
    Optional<IssueIntakeJobPrepared> prepare();

    void complete(IssueIntakeJobWork work, IssueIntakeJobOutcome outcome);
}
