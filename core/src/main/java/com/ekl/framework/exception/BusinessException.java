// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S099] 2027-01-01 업무 예외: 업무층은 HTTP를 모르고 이 예외를 던짐, HTTP 응답으로 바꾸는 곳은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A business failure the caller is told about: not found, forbidden, conflict, invalid input and the like. Business
 * classes throw a subclass and never an HTTP type; {@code GlobalExceptionHandler} in the web layer turns it into
 * the same problem response as before (status, {@code detail} = reason, extra properties such as {@code code}).
 * The message keeps the old form ({@code "404 NOT_FOUND"}, {@code 422 UNPROCESSABLE_CONTENT "REASON"}).
 */
public abstract class BusinessException extends RuntimeException {
    private final int status;
    private final String reason;
    private final Map<String, Object> properties = new LinkedHashMap<>();
    private final Map<String, String> headers = new LinkedHashMap<>();

    protected BusinessException(int status, String name, String reason) {
        super(status + " " + name + (reason == null ? "" : " \"" + reason + "\""));
        this.status = status;
        this.reason = reason;
    }

    /** The HTTP status the web layer answers with. */
    public int status() {
        return status;
    }

    /** The problem's detail, or null. */
    public String reason() {
        return reason;
    }

    /** Extra problem properties in the order they were added (for example {@code code}). */
    public Map<String, Object> properties() {
        return Collections.unmodifiableMap(properties);
    }

    /** Extra response headers (for example Retry-After). */
    public Map<String, String> headers() {
        return Collections.unmodifiableMap(headers);
    }

    /** Adds a problem property; returns this exception to throw. */
    public BusinessException with(String name, Object value) {
        properties.put(name, value);
        return this;
    }

    /** Sets the {@code code} property. */
    public BusinessException code(ErrorCode code) {
        return with("code", code.name());
    }

    protected void header(String name, String value) {
        headers.put(name, value);
    }
}
