// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 로그 AOP 시험용 Service 구현
package com.ekl.framework.logging.service;

import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ErrorCode;

public class SampleServiceImpl implements SampleService {
    private final SampleService inner;

    public SampleServiceImpl(SampleService inner) {
        this.inner = inner;
    }

    @Override
    public void work() {
    }

    @Override
    public void refuse() {
        throw new ConflictException().code(ErrorCode.ASSIGNMENT_CHANGED);
    }

    @Override
    public void crash() {
        throw new IllegalStateException("canary-data");
    }

    @Override
    public void callInner() {
        inner.crash();
    }
}
