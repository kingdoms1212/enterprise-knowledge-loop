// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 기본 쓰기 템플릿의 명령 순서(구현은 common/support의 CommandBlo: 업무 잠금 → 행 잠금 → 권한 → 버전)
package com.ekl.framework.blo;

import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

import com.ekl.framework.session.SessionContext;

/** The fixed command order the base write template runs in (implemented by common/support CommandBlo). */
public interface CommandGuard {
    /**
     * Takes the organization's work lock, then locks the row ({@code row}, which answers 404 when there is none),
     * checks {@code access}, then the version (409 when it moved); returns the locked row.
     */
    <T> T lockedForWork(SessionContext session, Supplier<T> row, Consumer<T> access, ToLongFunction<T> version,
                        Long expectedVersion);
}
