// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.framework.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

public abstract class BaseService<T, S> {
    @Transactional(readOnly = true)
    public Optional<T> findReadable(UUID id, S scope) {
        return read(id, scope);
    }

    protected abstract Optional<T> read(UUID id, S scope);
}
