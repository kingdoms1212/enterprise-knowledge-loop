// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S108] 2027-01-01 짧은 트랜잭션 두 단계(준비·저장)만, 모델 호출과 순서는 IssueIntakeJobFlow
package com.ekl.core.issue.service;

import java.util.Optional;

import com.ekl.core.issue.IssueIntakeJobOutcome;
import com.ekl.core.issue.IssueIntakeJobPrepared;
import com.ekl.core.issue.IssueIntakeJobWork;

/** The two database steps of a VOC intake job, each its own short transaction. */
public interface IssueIntakeJobService {
    /** Claims the next job and cleans its text; empty when there is none. */
    Optional<IssueIntakeJobPrepared> prepare();

    /** Saves the model's suggestion, or the rule result when the model gave none. */
    void complete(IssueIntakeJobWork work, IssueIntakeJobOutcome outcome);
}
