// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 IssueIntakeJobBlo 안의 중첩 타입을 모델 패키지로, 모델에 보낼 후보 목록(d1…, r1…)은 준비 단계가 만듦
package com.ekl.core.issue;

import java.util.List;

import com.ekl.common.support.OutboxLease;
import com.ekl.core.ai.TriagePort;

/**
 * One VOC job ready for the model: the cleaned text, the rule result, the gated prompt and the candidates. The
 * candidate keys (d1, d2 … and r1, r2 …) follow the order of {@code departments} and {@code references}; the saving
 * step maps the model's keys back with the same order.
 */
public record IssueIntakeJobWork(OutboxLease event, IssueIntakeJobInput input, String title, String body,
                                 IssueIntakeJobRule rule, String prompt, List<IssueIntakeJobDepartment> departments,
                                 List<IssueIntakeJobReference> references,
                                 List<TriagePort.Candidate> departmentChoices,
                                 List<TriagePort.Candidate> referenceChoices) {
}
