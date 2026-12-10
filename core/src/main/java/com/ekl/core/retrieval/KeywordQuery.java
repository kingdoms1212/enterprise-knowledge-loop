// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
package com.ekl.core.retrieval;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Builds the keyword part of hybrid search from a question.
 *
 * <p>Chunks are indexed with the {@code simple} text search configuration, so a Korean word is stored with its
 * particle attached ("규정은", "휴가를"). Passing the raw question to plainto_tsquery required every word, particle
 * included, to match exactly. Here common trailing particles are removed from each word and every word becomes an
 * OR-ed prefix term ("규정:* | 휴가:*"), which matches the word with any particle. The reranker then restores
 * precision. Terms contain only letters and digits, so the result is always a valid tsquery and carries no operators
 * from the user. When the index is built from Kiwi morphemes the same prefix terms still match.
 */
public final class KeywordQuery {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Pattern HANGUL = Pattern.compile("[\\uAC00-\\uD7A3]+");
    /** Longest first, so "에서는" is removed before "는". */
    private static final List<String> PARTICLES = List.of("에서는", "으로는", "에게서", "까지는", "부터는", "에서", "에게",
            "한테", "으로", "까지", "부터", "처럼", "보다", "마다", "이나", "이랑", "께서", "은", "는", "이", "가", "을", "를",
            "에", "의", "도", "만", "로", "와", "과", "랑");
    private static final int MAX_TERMS = 16;

    private KeywordQuery() {}

    /** Returns null when the question has no searchable word; the keyword branch then matches nothing. */
    public static String of(String question) {
        var terms = new LinkedHashSet<String>();
        var words = WORD.matcher(question.toLowerCase(Locale.ROOT));
        while (words.find() && terms.size() < MAX_TERMS) {
            var term = stem(words.group());
            if (term.codePointCount(0, term.length()) >= 2 || term.chars().allMatch(Character::isDigit)) {
                terms.add(term + ":*");
            }
        }
        return terms.isEmpty() ? null : String.join(" | ", new ArrayList<>(terms));
    }

    /**
     * [S063] The keyword query from analyzer tokens of the question (Kiwi morphemes, space separated), built the same
     * way: letters and digits only, two characters or more (or a number), OR-ed prefix terms.
     */
    public static String ofTokens(String tokens) {
        var terms = new LinkedHashSet<String>();
        var words = WORD.matcher(tokens.toLowerCase(Locale.ROOT));
        while (words.find() && terms.size() < MAX_TERMS) {
            var term = words.group();
            if (term.codePointCount(0, term.length()) >= 2 || term.chars().allMatch(Character::isDigit)) {
                terms.add(term + ":*");
            }
        }
        return terms.isEmpty() ? null : String.join(" | ", new ArrayList<>(terms));
    }

    static String stem(String word) {
        if (!HANGUL.matcher(word).matches()) return word;
        for (var particle : PARTICLES) {
            // Keep at least two syllables, so nouns such as "회의" or "직원" are not cut.
            if (word.endsWith(particle) && word.length() - particle.length() >= 2) {
                return word.substring(0, word.length() - particle.length());
            }
        }
        return word;
    }
}
