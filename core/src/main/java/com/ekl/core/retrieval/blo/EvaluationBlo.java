// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.retrieval.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.Evaluation;

public interface EvaluationBlo {
    UUID loadSet(SessionContext session, Evaluation.SetInput input);
    Evaluation.RunResult run(SessionContext session, UUID pipeline, Evaluation.RunInput input);
    Evaluation.Promoted promote(SessionContext session, UUID feedback, Evaluation.PromoteInput input);
}
