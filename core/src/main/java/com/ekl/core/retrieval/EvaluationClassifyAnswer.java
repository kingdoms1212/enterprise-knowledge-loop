// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 분류 평가 문항 하나의 모델 답(또는 실패 코드), flow가 모아 마무리 단계에 넘김
package com.ekl.core.retrieval;

import com.ekl.core.ai.TriagePort;

/** The model's triage of one CLASSIFY item, or the failure code when the call failed. */
public record EvaluationClassifyAnswer(Evaluation.Item item, TriagePort.Suggestion answer, String error) {
}
