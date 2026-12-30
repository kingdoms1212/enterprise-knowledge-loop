// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조: 기본 조회만 BaseBlo로(명령은 메서드마다 트랜잭션 설정이 달라 각 Service에 둠)
package com.ekl.framework.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.blo.ReadableBlo;
import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.ReadScope;
import org.springframework.transaction.annotation.Transactional;

/**
 * The base of a Service over one BLO: the read-only basics. Commands stay in each Service, where every method sets
 * its own transaction (isolation, read-only, rollback rules).
 */
public abstract class BaseService<T extends Record> {
    private final ReadableBlo<T> blo;

    protected BaseService(ReadableBlo<T> blo) {
        this.blo = blo;
    }

    @Transactional(readOnly = true)
    public Optional<T> findReadable(ReadScope scope) {
        return blo.findReadable(scope);
    }

    @Transactional(readOnly = true)
    public Optional<T> findReadable(UUID id, ReadScope scope) {
        return blo.findReadable(id, scope);
    }

    @Transactional(readOnly = true)
    public List<T> listReadable(ReadAccess access, Query<T> query) {
        return blo.listReadable(access, query);
    }
}
