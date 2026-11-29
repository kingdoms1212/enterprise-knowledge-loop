package com.ekl.core.feedback.service;

import com.ekl.common.auth.RequestActor;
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
