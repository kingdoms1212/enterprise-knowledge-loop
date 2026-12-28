// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S074] 2026-12-28 답변 속 내부 링크 허용 목록과 권한 재확인
package com.ekl.core.retrieval;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InternalLinksTest {
    private static final UUID READABLE = UUID.randomUUID();
    private static final UUID HIDDEN = UUID.randomUUID();

    @Test
    void onlyReadableTargetsKeepTheirLink() {
        var asked = new HashSet<String>();
        var answer = "A [문서](/documents?document=" + READABLE + ") B [숨은 문서](/documents?document=" + HIDDEN
                + ") C [지식](/department-inbox?version=" + READABLE + ") [s1]";
        var result = InternalLinks.keepReadable(answer, (type, id) -> {
            asked.add(type + ":" + id);
            return id.equals(READABLE);
        });
        assertThat(result.answer()).isEqualTo("A [문서](/documents?document=" + READABLE + ") B 숨은 문서 C [지식]"
                + "(/department-inbox?version=" + READABLE + ") [s1]");
        assertThat(result.kept()).isEqualTo(2);
        assertThat(result.removed()).isEqualTo(1);
        assertThat(asked).isEqualTo(Set.of("DOCUMENT:" + READABLE, "DOCUMENT:" + HIDDEN, "KNOWLEDGE_VERSION:" + READABLE));
    }

    @Test
    void theGuardLetsInternalLinksThroughAndStillBlocksEveryOtherLink() {
        assertThat(OutputGuard.blocks("규정 [문서](/documents?document=" + READABLE + ") [s1]")).isFalse();
        assertThat(OutputGuard.blocks("규정 [지식](/knowledge?version=" + READABLE + ") [s1, s2]")).isFalse();
        for (var hostile : new String[] {
                "[문서](https://evil.example/documents?document=" + READABLE + ")",
                "[문서](//evil.example/documents?document=" + READABLE + ")",
                "[문서](/documents?document=" + READABLE + "&next=https://evil.example)",
                "[문서](/operations)",
                "![](/documents?document=" + READABLE + ")",
                "[<img src=x onerror=alert(1)>](/documents?document=" + READABLE + ")",
                "[문서](/documents?document=" + READABLE + ") <script>x</script>"}) {
            assertThat(OutputGuard.blocks(hostile)).as(hostile).isTrue();
        }
    }
}
