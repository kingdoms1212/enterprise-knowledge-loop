// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 답변 속 EKL 내부 링크(문서·지식 상세)는 응답 전에 묻는 사람의 권한으로 다시 확인
package com.ekl.core.retrieval;

import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown links to an EKL detail page, the only links an answer may carry (the AI service keeps exactly these and
 * removes every other link). Each target names a resource: a document, or a knowledge version (the workspace page and
 * the department inbox show the same version). Before an answer leaves Core every link is checked with the asking
 * user's permissions; a link to something they cannot read now loses its target and only its text stays.
 */
public final class InternalLinks {
    private static final String UUID_RE = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    static final Pattern LINK = Pattern.compile("(?<!!)\\[([^\\[\\]\\n]{1,200})]\\(/(documents\\?document=|knowledge\\?version="
            + "|department-inbox\\?version=)(" + UUID_RE + ")\\)");

    private InternalLinks() {
    }

    /** The resource type a link target names: DOCUMENT or KNOWLEDGE_VERSION. */
    static String type(String route) {
        return route.startsWith("documents") ? "DOCUMENT" : "KNOWLEDGE_VERSION";
    }

    /** The answer with every link removed, its text kept: what {@link OutputGuard} checks for anything else. */
    public static String withoutLinks(String answer) {
        return LINK.matcher(answer).replaceAll(match -> Matcher.quoteReplacement(match.group(1)));
    }

    /**
     * Keeps a link only when {@code readable(type, id)} says the user may read that resource; any other link becomes
     * its text. Counts the removed ones through {@code removed}.
     */
    public static Result keepReadable(String answer, BiPredicate<String, UUID> readable) {
        int[] removed = {0};
        int[] kept = {0};
        var result = LINK.matcher(answer).replaceAll(match -> {
            var id = UUID.fromString(match.group(3));
            if (readable.test(type(match.group(2)), id)) {
                kept[0]++;
                return Matcher.quoteReplacement(match.group());
            }
            removed[0]++;
            return Matcher.quoteReplacement(match.group(1));
        });
        return new Result(result, kept[0], removed[0]);
    }

    public record Result(String answer, int kept, int removed) {
    }
}
