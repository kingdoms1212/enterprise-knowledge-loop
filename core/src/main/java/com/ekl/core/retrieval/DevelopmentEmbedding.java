// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.core.retrieval;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Deterministic token hashing for verifying the vector workflow with local fixtures. */
public final class DevelopmentEmbedding {
    public static final String RUNTIME = "ekl-dummy-hash-v1";
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]{2,}");

    private DevelopmentEmbedding() {}

    public static String vector(String text, int dimensions) {
        if (dimensions < 16 || dimensions > 1024) return null;
        var features = new int[dimensions];
        var tokens = TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        boolean matched = false;
        while (tokens.find()) {
            int hash = tokens.group().hashCode();
            features[Math.floorMod(hash, dimensions)]++;
            matched = true;
        }
        if (!matched) return null;
        var values = new ArrayList<String>(dimensions);
        for (int feature : features) values.add(Integer.toString(feature));
        return "[" + String.join(",", values) + "]";
    }

    public static double tokenCoverage(String question, String text) {
        Set<String> terms = Set.copyOf(TOKEN.matcher(question.toLowerCase(Locale.ROOT)).results()
                .map(match -> match.group()).toList());
        if (terms.isEmpty()) return 0;
        long matched = TOKEN.matcher(text.toLowerCase(Locale.ROOT)).results().map(match -> match.group()).distinct()
                .filter(terms::contains).count();
        return matched / (double) terms.size();
    }

    public record Model(UUID id, int dimensions) {}
}
