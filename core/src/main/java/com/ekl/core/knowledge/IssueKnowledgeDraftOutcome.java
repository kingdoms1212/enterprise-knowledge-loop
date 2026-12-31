// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 IssueKnowledgeBlo 안의 중첩 타입을 모델 패키지로(flow가 만들고 저장 단계가 받음)
package com.ekl.core.knowledge;

import com.ekl.core.ai.KnowledgeDraftPort;

/** Either the model's draft or why there is none, and whether to try again later. */
public record IssueKnowledgeDraftOutcome(KnowledgeDraftPort.Draft draft, String error, boolean retryable) {
}
