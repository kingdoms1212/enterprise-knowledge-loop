// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
package com.ekl.core.job;

import com.ekl.core.job.blo.DocumentParseBlo;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class DocumentParseScheduler {
    private final DocumentParseBlo parser;

    DocumentParseScheduler(DocumentParseBlo parser) {
        this.parser = parser;
    }

    @Scheduled(fixedDelayString = "${ekl.ai.parse-poll-ms}")
    public void poll() {
        parser.processNext();
    }
}
