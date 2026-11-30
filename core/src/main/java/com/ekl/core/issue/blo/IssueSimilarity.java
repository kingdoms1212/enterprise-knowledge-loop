// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.issue.blo;

import java.util.HashSet;
import java.util.Set;

/**
 * Duplicate-candidate score without a model: Dice coefficient of character bigrams, title weighted over body.
 * Character bigrams work for Korean text, where word endings (조사) break whole-word matching. The score only orders
 * candidates for a person; it never links or closes an issue by itself.
 */
final class IssueSimilarity {
    static final double MEDIUM = 0.25;
    static final double HIGH = 0.5;
    private static final double TITLE_WEIGHT = 0.6;

    private IssueSimilarity() {
    }

    record Text(String title, String body) {
        boolean isEmpty() {
            return grams(title).isEmpty() && grams(body).isEmpty();
        }
    }

    static double score(Text left, Text right) {
        var leftTitle = grams(left.title());
        var rightTitle = grams(right.title());
        var leftBody = grams(left.body());
        var rightBody = grams(right.body());
        if (leftBody.isEmpty() || rightBody.isEmpty()) return dice(leftTitle, rightTitle);
        return TITLE_WEIGHT * dice(leftTitle, rightTitle) + (1 - TITLE_WEIGHT) * dice(leftBody, rightBody);
    }

    static Set<String> grams(String text) {
        var result = new HashSet<String>();
        if (text == null) return result;
        var normalized = text.toLowerCase().codePoints().filter(Character::isLetterOrDigit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
        var points = normalized.codePoints().toArray();
        if (points.length == 1) result.add(normalized);
        for (int i = 0; i + 1 < points.length; i++) {
            result.add(new String(points, i, 2));
        }
        return result;
    }

    static double dice(Set<String> left, Set<String> right) {
        if (left.isEmpty() || right.isEmpty()) return 0;
        int shared = 0;
        for (var gram : left) {
            if (right.contains(gram)) shared++;
        }
        return 2.0 * shared / (left.size() + right.size());
    }
}
