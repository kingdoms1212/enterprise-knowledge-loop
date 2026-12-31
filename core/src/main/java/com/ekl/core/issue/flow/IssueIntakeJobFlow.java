// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 정제(Service) → 분류 제안 모델 호출(트랜잭션 밖) → 결과 저장(Service)
package com.ekl.core.issue.flow;

/** One VOC intake job: no transaction here; each database step is its own Service call. */
public interface IssueIntakeJobFlow {
    /** False when there was no job. */
    boolean processNext();
}
