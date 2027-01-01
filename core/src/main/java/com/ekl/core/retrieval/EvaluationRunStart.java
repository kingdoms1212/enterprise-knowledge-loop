// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 평가 실행을 flow로 나누며 단계 사이에 오가는 값: 시작(Service)에서 만들고 마무리(Service)가 받음
package com.ekl.core.retrieval;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A started evaluation run: the PENDING run row, the set and its items, the evaluated pipeline and the environment
 * recorded with it. {@code classify} is set only for a CLASSIFY set.
 */
public record EvaluationRunStart(UUID run, UUID organization, UUID version, DocumentQuery.Pipeline pipeline,
                                 Evaluation.SetSummary set, List<Evaluation.Item> items,
                                 Map<String, Object> environment, EvaluationClassifyInput classify) {
    /** The final top sources a question is scored on (hit and MRR at 5). */
    public static final int TOP_K = 5;

    public boolean injection() {
        return "INJECTION".equals(set.task());
    }
}
