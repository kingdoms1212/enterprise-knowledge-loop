// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 명령의 조직 잠금과 한 번만 실행(멱등 키)
package com.ekl.framework.blo;

import java.util.UUID;
import java.util.function.Supplier;

import com.ekl.framework.session.SessionContext;

/** Organization locks and idempotent execution for commands (implemented by the common CommandBlo). */
public interface CommandGate {
    /** Serializes the organization's business writes that do not change who can read or search what. */
    void lockWork(UUID organization);

    /** Work lock, then the search-eligibility gate: for permission, publication and pipeline changes. */
    void lockOrganization(UUID organization);

    /** Runs the command once per idempotency key; a repeat replays the stored result. */
    CommandResult once(SessionContext session, String operation, String key, byte[] hash, int status,
                       Supplier<CommandResult> command);
}
