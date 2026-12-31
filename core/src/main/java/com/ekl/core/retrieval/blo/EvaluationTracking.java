// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 EvaluationBloImpl에서 실험 기록 전송을 옮김(동작 같음)
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.retrieval.blo;

import java.util.Map;
import java.util.UUID;

import com.ekl.core.retrieval.Evaluation;

interface EvaluationTracking {
    /**
     * Numbers and configuration names only, after the run is committed: the database row is the verdict of record and
     * a tracker failure only logs.
     */
    void track(UUID run, Evaluation.SetSummary set, UUID version, Map<String, Object> environment, String verdict,
            Map<String, Object> metrics);
}
