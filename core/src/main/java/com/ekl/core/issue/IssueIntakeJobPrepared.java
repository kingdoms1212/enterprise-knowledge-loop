// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 IssueIntakeJobBlo 안의 중첩 타입을 모델 패키지의 top-level 타입으로
// [S108] 2027-01-01 준비된 일은 모델 패키지의 IssueIntakeJobWork
package com.ekl.core.issue;

/** Empty work: the job finished in the preparing step (quarantined, rule only, input gone). */
public record IssueIntakeJobPrepared(IssueIntakeJobWork work) {
}
