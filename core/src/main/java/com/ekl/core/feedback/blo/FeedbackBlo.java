package com.ekl.core.feedback.blo;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.feedback.Feedback;

public interface FeedbackBlo {
    Feedback.Result submit(SessionContext session, Feedback.Submit input);
}
