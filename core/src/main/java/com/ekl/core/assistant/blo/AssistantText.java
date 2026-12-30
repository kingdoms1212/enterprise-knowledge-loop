// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 AssistantBloImpl에서 결과 길이와 글 자르기을 옮김(동작 같음)
package com.ekl.core.assistant.blo;


/** Limits and small text rules of a run. */
final class AssistantText {
    static final int RESULT_TEXT = 600;
    static final int SEARCH_LIMIT = 5;
    static final int RELATED_LIMIT = 3;
    static final int RUNS_SHOWN = 5;

    private AssistantText() {
    }

    static String next(AssistantRunProgress run, String prefix) {
        return prefix + (run.keys.keySet().stream().filter(key -> key.startsWith(prefix)).count() + 1);
    }

    static String cut(String value, int length) {
        if (value == null) return "";
        return value.length() <= length ? value : value.substring(0, length);
    }

    static int millis(long started) {
        return (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);
    }
}
