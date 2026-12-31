// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S101] 2027-01-01 명령 순서의 첫 단계(조직 잠금) 종류
package com.ekl.common.support;

/** Which organization lock a command takes first (CommandBlo.locked). */
public enum CommandLock {
    /** No organization lock here (the caller took it already, or the command needs none). */
    NONE,
    /** The organization's business work lock. */
    WORK,
    /** Work lock and search-eligibility gate: for permission, publication and pipeline changes. */
    ORGANIZATION
}
