// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.retrieval;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KeywordQueryTest {
    @Test
    void stripsParticlesAndOrsPrefixTerms() {
        assertThat(KeywordQuery.of("검색 운영 매뉴얼에서 장애 대응은 어떻게 해?"))
                .isEqualTo("검색:* | 운영:* | 매뉴얼:* | 장애:* | 대응:* | 어떻게:*");
        assertThat(KeywordQuery.of("휴가를 신청하려면 결재선이 필요한가요"))
                .isEqualTo("휴가:* | 신청하려면:* | 결재선:* | 필요한가요:*");
    }

    @Test
    void kiwiTokensBecomePrefixTermsWithoutDuplicatesOrSingleSyllables() {
        // [S063] tokens from the AI service for "결제 오류 E7731이 나면 PG 인증서 만료를"
        assertThat(KeywordQuery.ofTokens("결제 오류 e 7731 나 pg 인증 서 만료 e7731 pg"))
                .isEqualTo("결제:* | 오류:* | 7731:* | pg:* | 인증:* | 만료:* | e7731:*");
        assertThat(KeywordQuery.ofTokens("서 & |")).isNull();
    }

    @Test
    void keepsShortNounsAndNumbersAndDropsOperators() {
        assertThat(KeywordQuery.stem("회의")).isEqualTo("회의");
        assertThat(KeywordQuery.stem("직원")).isEqualTo("직원");
        assertThat(KeywordQuery.of("VPN 2024년 & | ! ' 회의")).isEqualTo("vpn:* | 2024년:* | 회의:*");
        assertThat(KeywordQuery.of("? !")).isNull();
    }

    @Test
    void literalVectorIsLocaleIndependent() {
        assertThat(ModelTextEmbedding.literal(new float[] {0.5f, -1.25f})).isEqualTo("[0.5000000,-1.250000]");
    }
}
