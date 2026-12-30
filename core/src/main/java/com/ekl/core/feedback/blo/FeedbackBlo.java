// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.feedback.blo;

import com.ekl.framework.session.SessionContext;
import com.ekl.core.feedback.Feedback;

public interface FeedbackBlo {
    Feedback.Result submit(SessionContext session, Feedback.Submit input);
}
