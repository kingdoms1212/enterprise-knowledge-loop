// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.feedback.service;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.auth.service.LoginService;
import com.ekl.core.feedback.Feedback;
import com.ekl.core.feedback.blo.FeedbackBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class FeedbackServiceImpl implements FeedbackService {
    private final LoginService login;
    private final FeedbackBlo blo;

    FeedbackServiceImpl(LoginService login, FeedbackBlo blo) {
        this.login = login;
        this.blo = blo;
    }

    @Override
    @Transactional
    public Feedback.Result submit(RequestActor actor, Feedback.Submit input) {
        return blo.submit(login.current(actor), input);
    }
}
