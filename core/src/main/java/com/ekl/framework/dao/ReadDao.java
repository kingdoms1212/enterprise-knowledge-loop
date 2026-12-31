// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 조회 템플릿(BaseBloImpl)이 부르는 DAO 조회: 표 정보, 권한 조회, 검색
package com.ekl.framework.dao;

import java.util.List;
import java.util.Optional;

/** The reads every table DAO has (BaseDao and AppendOnlyDao), as the base BLO template calls them. */
public interface ReadDao<T extends Record> {
    Table<T> table();

    /** One row under a permission decision (secured tables only). */
    Optional<T> findReadable(ReadScope scope);

    List<T> findBySearch(ReadAccess access, Query<T> query);

    long countBySearch(ReadAccess access, Query<T> query);
}
