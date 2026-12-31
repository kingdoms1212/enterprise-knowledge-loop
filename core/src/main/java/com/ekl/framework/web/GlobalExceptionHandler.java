// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S099] 2027-01-01 업무 예외를 HTTP 응답으로 바꾸는 한 곳: 예전 ResponseStatusException과 같은 상태·문제 응답(JSON) 모양
// [S100] 2027-01-01 Service를 거치지 않은 업무 예외(Controller·변환)만 WARN 한 줄, Service 로그가 남긴 것은 다시 안 남김
package com.ekl.framework.web;

import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.logging.FailureLog;
import com.ekl.framework.logging.RequestIdFilter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * The only place a business exception becomes an HTTP answer. It is handed to the application's problem-details
 * handler as the ResponseStatusException the business code used to throw (same status, detail = reason, the same
 * extra properties and headers), so the JSON a client sees does not change.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {
    private static final Logger LOG = LogManager.getLogger("com.ekl.framework.logging.web");
    private final ResponseEntityExceptionHandler problems;

    public GlobalExceptionHandler(ResponseEntityExceptionHandler problems) {
        this.problems = problems;
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Object> handle(BusinessException failure, WebRequest request) throws Exception {
        if (FailureLog.first(failure)) {
            LOG.warn("web outcome=FAILURE error_type={} status={} code={} request_id={}", failure.getClass().getSimpleName(),
                    failure.status(), failure.properties().get("code"), ThreadContext.get(RequestIdFilter.KEY));
        }
        return problems.handleException(answer(failure), request);
    }

    /** The ResponseStatusException that stands for the failure. */
    public static ResponseStatusException answer(BusinessException failure) {
        var headers = new HttpHeaders();
        failure.headers().forEach(headers::set);
        var answer = new ResponseStatusException(HttpStatusCode.valueOf(failure.status()), failure.reason(), failure) {
            @Override
            public HttpHeaders getHeaders() {
                return headers;
            }
        };
        failure.properties().forEach(answer.getBody()::setProperty);
        return answer;
    }
}
