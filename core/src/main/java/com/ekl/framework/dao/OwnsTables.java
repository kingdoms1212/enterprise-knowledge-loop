// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: Base 구조 밖에 두기로 한 DAO(검색 기록·정책 그래프)가 소유하는 표
package com.ekl.framework.dao;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The tables a DAO outside the Base structure owns (the search trail of a query, the policy graph): it is their one
 * writer, as a {@link Table} declaration makes a Base DAO the one writer of its tables. Checked at start with the
 * Base DAOs' tables, so no table has two owners.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface OwnsTables {
    /** {@code schema.table} names. */
    String[] value();
}
