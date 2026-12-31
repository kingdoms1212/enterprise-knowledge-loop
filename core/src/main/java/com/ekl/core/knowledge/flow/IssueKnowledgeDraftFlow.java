// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 트랜잭션 없는 흐름(flow): 받기 → 준비 → 초안 모델 호출(트랜잭션 밖) → 저장, 단계마다 Service
package com.ekl.core.knowledge.flow;

/** The next AI draft asked for at close time: no transaction here; each database step is its own Service call. */
public interface IssueKnowledgeDraftFlow {
    /** False when nothing was waiting. */
    boolean processNext();
}
