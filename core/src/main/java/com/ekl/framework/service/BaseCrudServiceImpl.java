// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 쓰기 템플릿 구현: 세션을 꺼내 BLO에 맡김
package com.ekl.framework.service;

import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.ekl.framework.blo.BaseCrudBlo;
import com.ekl.framework.dao.Values;
import com.ekl.framework.session.CurrentSession;
import com.ekl.framework.session.RequestActor;

/** The write template of an object's Service, on top of {@link BaseServiceImpl}. */
public abstract class BaseCrudServiceImpl<T extends Record, B extends BaseCrudBlo<T>> extends BaseServiceImpl<T, B>
        implements BaseCrudService<T> {
    protected BaseCrudServiceImpl(CurrentSession sessions, B blo) {
        super(sessions, blo);
    }

    @Override
    @Transactional
    public T create(RequestActor actor, Values values) {
        return blo.create(session(actor), values);
    }

    @Override
    @Transactional
    public T update(RequestActor actor, UUID id, long expectedVersion, Values values) {
        return blo.update(session(actor), id, expectedVersion, values);
    }

    @Override
    @Transactional
    public void delete(RequestActor actor, UUID id, long expectedVersion) {
        blo.delete(session(actor), id, expectedVersion);
    }
}
