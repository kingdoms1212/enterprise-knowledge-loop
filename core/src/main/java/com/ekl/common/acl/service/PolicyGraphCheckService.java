// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S052] 2026-12-09 원장과 검색 조회 표의 정합성 점검
package com.ekl.common.acl.service;

/**
 * Compares the two search lookup tables (resource_policy_paths, resource_dependency_closure) with the ledger and
 * rewrites the rows of any resource that differs. The tables are derived data, so the ledger always wins.
 */
public interface PolicyGraphCheckService {
    record Result(int paths, int dependencies) {}

    Result checkAndRepair();
}
