// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 EvaluationBloImpl에서 분류 평가(CLASSIFY) 적재와 실행을 옮김(동작 같음)
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.retrieval.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.Evaluation;

interface EvaluationClassify {
    /**
     * A CLASSIFY set: each item is a cleaned VOC text with the type and main department a reviewer expects. The
     * department is given by name and must name exactly one active department, so the set means the same on every
     * run. Items are asked as nobody (no retrieval happens), so the loader is recorded as their subject.
     */
    UUID loadClassifySet(SessionContext session, Evaluation.SetInput input, byte[] hash);

    /**
     * Asks the triage prompt about every item with the organization's departments as candidates, the way the intake
     * job does, and compares the answers with the expected type and department. The keyword rule is scored on the
     * same items as the baseline the prompt has to beat. The model is called with no transaction open.
     */
    Evaluation.RunResult runClassify(SessionContext session, UUID version, Evaluation.SetSummary set, String prompt);
}
