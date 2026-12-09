// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
package com.ekl.core.retrieval;

import java.util.regex.Pattern;

/**
 * Core's last check on a generated answer before it leaves Core (the AI service removes links first; this check
 * stays in case it did not). Citation markers such as [s1] are allowed; any URL, markdown link or image, or HTML tag
 * blocks the answer. The release gate runs the same rule against hostile sample outputs.
 */
public final class OutputGuard {
    private static final Pattern LINKS = Pattern.compile("(?i)(?:[a-z][a-z0-9+.-]*://|www\\.|\\]\\s*(?:\\(|\\[)|!\\[|<[^>]*>)");
    private static final Pattern CITATIONS = Pattern.compile("\\[\\s*s\\d{1,3}(?:\\s*,\\s*s\\d{1,3})*\\s*]");

    private OutputGuard() {
    }

    public static boolean blocks(String answer) {
        return answer == null || answer.isBlank() || LINKS.matcher(CITATIONS.matcher(answer).replaceAll("")).find();
    }
}
