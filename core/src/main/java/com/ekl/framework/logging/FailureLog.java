// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S100] 2027-01-01 예외는 한 번만 기록: 이미 남긴 예외 표시, 예상 밖 예외는 메시지 없이 클래스 이름과 스택만
package com.ekl.framework.logging;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Which failures were already written to the log (so the Service log and the web handler never both write one),
 * and the message-free copy of a failure for its stack trace: exception messages can hold input data, so only class
 * names and stack frames are logged.
 */
public final class FailureLog {
    private static final Set<Throwable> LOGGED = Collections.newSetFromMap(
            Collections.synchronizedMap(new WeakHashMap<Throwable, Boolean>()));

    private FailureLog() {
    }

    /** True the first time it is asked for this failure (the caller then logs it). */
    public static boolean first(Throwable failure) {
        return LOGGED.add(failure);
    }

    /** The failure (and its causes) with each message replaced by the class name: the stack, no data. */
    public static Throwable stackOnly(Throwable failure) {
        return copy(failure, 0);
    }

    private static Throwable copy(Throwable failure, int depth) {
        var copy = new LoggedFailure(failure.getClass().getName());
        copy.setStackTrace(failure.getStackTrace());
        if (failure.getCause() != null && failure.getCause() != failure && depth < 10) {
            copy.initCause(copy(failure.getCause(), depth + 1));
        }
        return copy;
    }

    /** Stands for a logged failure; its message is the original class name. */
    static final class LoggedFailure extends RuntimeException {
        LoggedFailure(String type) {
            super(type, null, false, true);
        }

        @Override
        public String toString() {
            return getMessage();
        }
    }
}
