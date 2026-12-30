// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.feedback.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.core.feedback.Feedback;

public interface FeedbackService {
    Feedback.Result submit(RequestActor actor, Feedback.Submit input);
}
