// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S099] 2027-01-01 업무 예외: 업무층은 HTTP를 모르고 이 예외를 던짐, HTTP 응답으로 바꾸는 곳은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.exception;

/** 413: the content is too large. */
public class TooLargeException extends BusinessException {
    public TooLargeException() {
        this(null);
    }

    public TooLargeException(String reason) {
        super(413, "CONTENT_TOO_LARGE", reason);
    }
}
