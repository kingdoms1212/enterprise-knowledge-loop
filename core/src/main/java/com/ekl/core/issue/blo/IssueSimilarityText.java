// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 IssueSimilarity 안의 중첩 타입을 같은 BLO 패키지의 top-level 타입으로(BLO 작업 상태라 패키지 안 접근 유지)
package com.ekl.core.issue.blo;

import java.util.HashSet;
import java.util.Set;

public record IssueSimilarityText(String title, String body) {
    boolean isEmpty() {
        return IssueSimilarity.grams(title).isEmpty() && IssueSimilarity.grams(body).isEmpty();
    }
}
