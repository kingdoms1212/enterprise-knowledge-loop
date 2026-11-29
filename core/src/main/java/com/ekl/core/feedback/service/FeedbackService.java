package com.ekl.core.feedback.service;

import com.ekl.common.auth.RequestActor;
import com.ekl.core.feedback.Feedback;

public interface FeedbackService {
    Feedback.Result submit(RequestActor actor, Feedback.Submit input);
}
