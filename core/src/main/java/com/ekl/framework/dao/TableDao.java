// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: BLO가 DAO 인터페이스로 부르는 기본 동작
// [S103] 2027-01-01 운영 코드에서 부르는 곳이 없는 메서드 지움
package com.ekl.framework.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The base operations of a table DAO as its interface exposes them to BLOs (implemented by {@link BaseDao}). */
public interface TableDao<T extends Record> {
    Optional<T> findReadable(ReadScope scope);

    List<T> findBySearch(ReadAccess access, Query<T> query);

    long countBySearch(ReadAccess access, Query<T> query);

    int insert(Values values);

    long updateVersioned(UUID id, long expectedVersion, Values set);

    int delete(UUID organizationId, UUID id);

    Optional<T> lockForUpdate(UUID organizationId, UUID id);
}
