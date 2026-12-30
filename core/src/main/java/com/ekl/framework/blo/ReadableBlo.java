// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: BaseService가 BLO 인터페이스로 부르는 기본 조회
package com.ekl.framework.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.dao.Query;
import com.ekl.framework.dao.ReadAccess;
import com.ekl.framework.dao.ReadScope;

/** The base reads of a BLO as its interface exposes them (implemented by {@link BaseBlo}). */
public interface ReadableBlo<T extends Record> {
    Optional<T> findReadable(ReadScope scope);

    Optional<T> findReadable(UUID id, ReadScope scope);

    List<T> listReadable(ReadAccess access, Query<T> query);

    long countReadable(ReadAccess access, Query<T> query);
}
