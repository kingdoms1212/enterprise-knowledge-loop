// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 쓰기 템플릿 인터페이스(Spring Data CrudRepository처럼 조회+쓰기)
package com.ekl.framework.blo;

import java.util.UUID;

import com.ekl.framework.dao.Values;
import com.ekl.framework.session.SessionContext;

/** The base reads and writes of a BLO over one table (implemented by {@link BaseCrudBloImpl}). */
public interface BaseCrudBlo<T extends Record> extends BaseBlo<T> {
    T create(SessionContext session, Values values);

    T update(SessionContext session, UUID id, long expectedVersion, Values values);

    void delete(SessionContext session, UUID id, long expectedVersion);
}
