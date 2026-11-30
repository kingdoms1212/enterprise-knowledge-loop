// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
package com.ekl.core.issue.blo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class IssueSimilarityTest {
    @Test
    void sameSymptomWithDifferentEndingsScoresHigherThanUnrelated() {
        var base = new IssueSimilarity.Text("문서 검색이 느립니다", "업데이트 후 문서 검색이 8초 이상 걸립니다.");
        var similar = new IssueSimilarity.Text("문서 검색 속도가 느려요", "오전에 문서 검색이 오래 걸려요.");
        var unrelated = new IssueSimilarity.Text("비밀번호 초기화 메일 미수신", "초기화 메일이 오지 않습니다.");

        assertThat(IssueSimilarity.score(base, similar)).isGreaterThanOrEqualTo(IssueSimilarity.MEDIUM);
        assertThat(IssueSimilarity.score(base, unrelated)).isLessThan(IssueSimilarity.MEDIUM);
        assertThat(IssueSimilarity.score(base, base)).isCloseTo(1.0, within(1e-9));
    }

    @Test
    void emptyOrPunctuationOnlyTextHasNoGrams() {
        assertThat(IssueSimilarity.grams(null)).isEmpty();
        assertThat(IssueSimilarity.grams(" .,! ")).isEmpty();
        assertThat(new IssueSimilarity.Text(null, "  ").isEmpty()).isTrue();
        assertThat(IssueSimilarity.score(new IssueSimilarity.Text("검색", null),
                new IssueSimilarity.Text("검색", "본문"))).isEqualTo(1.0);
    }
}
