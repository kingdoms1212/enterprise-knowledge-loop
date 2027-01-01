// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 분류 평가를 flow로 나누며 모델에 보낼 것(프롬프트와 부서 후보 d1, d2 …)을 시작 단계가 만듦
package com.ekl.core.retrieval;

import java.util.List;

import com.ekl.core.ai.TriagePort;
import com.ekl.core.issue.IssueIntakeJobDepartment;

/** The triage prompt and the department candidates, in the order the model's keys (d1, d2 …) refer to. */
public record EvaluationClassifyInput(String prompt, List<IssueIntakeJobDepartment> departments,
                                      List<TriagePort.Candidate> candidates) {
}
