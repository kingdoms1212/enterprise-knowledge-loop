// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 세션은 Service 입구에서(CurrentSession)
package com.ekl.core.feedback.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.CurrentSession;
import com.ekl.core.feedback.Feedback;
import com.ekl.core.feedback.blo.FeedbackBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class FeedbackServiceImpl implements FeedbackService {
    private final CurrentSession sessions;
    private final FeedbackBlo blo;

    FeedbackServiceImpl(CurrentSession sessions, FeedbackBlo blo) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional
    public Feedback.Result submit(RequestActor actor, Feedback.Submit input) {
        return blo.submit(sessions.current(actor), input);
    }
}
