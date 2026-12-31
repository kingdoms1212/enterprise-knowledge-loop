// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S099] 2027-01-01 업무 예외: 업무층은 HTTP를 모르고 이 예외를 던짐, HTTP 응답으로 바꾸는 곳은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.framework.exception;

/** 400: the request cannot be read. */
public class BadRequestException extends BusinessException {
    public BadRequestException() {
        this(null);
    }

    public BadRequestException(String reason) {
        super(400, "BAD_REQUEST", reason);
    }
}
