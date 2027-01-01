// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 AssistantBloImpl에서 결과 길이와 글 자르기을 옮김(동작 같음)
// [S108] 2027-01-01 단계(BLO)와 도구 호출(flow)이 같이 쓰는 값·계산이라 모델 패키지로
package com.ekl.core.assistant;


/** Limits and small text rules of a run. */
public final class AssistantText {
    /** The most steps one run takes before it stops. */
    public static final int MAX_STEPS = 6;
    public static final int RESULT_TEXT = 600;
    public static final int SEARCH_LIMIT = 5;
    public static final int RELATED_LIMIT = 3;
    public static final int RUNS_SHOWN = 5;

    private AssistantText() {
    }

    public static String next(AssistantRunProgress run, String prefix) {
        return prefix + (run.keys().keySet().stream().filter(key -> key.startsWith(prefix)).count() + 1);
    }

    public static String cut(String value, int length) {
        if (value == null) return "";
        return value.length() <= length ? value : value.substring(0, length);
    }

    public static int millis(long started) {
        return (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);
    }
}
