// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S074] 2026-12-28 EKL 내부 상세 링크(InternalLinks)만 통과, 권한 확인은 질의 흐름에서
package com.ekl.core.retrieval;

import java.util.regex.Pattern;

/**
 * Core's last check on a generated answer before it leaves Core (the AI service removes links first; this check
 * stays in case it did not). Citation markers such as [s1] and links to an EKL detail page ({@link InternalLinks}, checked
 * against the reader separately) are allowed; any other URL, markdown link or image, or HTML tag blocks the answer. The release gate runs the same rule against hostile sample outputs.
 */
public final class OutputGuard {
    private static final Pattern LINKS = Pattern.compile("(?i)(?:[a-z][a-z0-9+.-]*://|www\\.|\\]\\s*(?:\\(|\\[)|!\\[|<[^>]*>)");
    private static final Pattern CITATIONS = Pattern.compile("\\[\\s*s\\d{1,3}(?:\\s*,\\s*s\\d{1,3})*\\s*]");

    private OutputGuard() {
    }

    public static boolean blocks(String answer) {
        return answer == null || answer.isBlank()
                || LINKS.matcher(CITATIONS.matcher(InternalLinks.withoutLinks(answer)).replaceAll("")).find();
    }
}
