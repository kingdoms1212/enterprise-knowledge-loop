// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 쓰기 템플릿 인터페이스(Spring Data CrudRepository처럼 조회+쓰기)
package com.ekl.framework.service;

import java.util.UUID;

import com.ekl.framework.dao.Values;
import com.ekl.framework.session.RequestActor;

/** The base reads and writes of an object's Service (implemented by {@link BaseCrudServiceImpl}). */
public interface BaseCrudService<T extends Record> extends BaseService<T> {
    T create(RequestActor actor, Values values);

    T update(RequestActor actor, UUID id, long expectedVersion, Values values);

    void delete(RequestActor actor, UUID id, long expectedVersion);
}
