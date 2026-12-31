// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 IssueIntakeJobBlo 안의 중첩 타입을 모델 패키지로(flow가 만들고 저장 단계가 받음)
package com.ekl.core.issue;

import com.ekl.core.ai.TriagePort;

/** Either the model's suggestion or why there is none. */
public record IssueIntakeJobOutcome(TriagePort.Suggestion suggestion, String errorCode, boolean retryable) {
}
