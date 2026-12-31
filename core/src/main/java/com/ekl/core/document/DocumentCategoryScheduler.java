// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S082] 2026-12-30 문서를 올리고 파싱이 끝나면 로컬 LLM이 성격을 제안
// [S108] 2027-01-01 흐름(작업 받기 → 모델 호출 → 저장)은 flow로 옮기고 스케줄러는 시각만 정함
package com.ekl.core.document;

import com.ekl.core.document.flow.DocumentCategoryFlow;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** When the work runs; the work itself (no transaction, each database step its own Service call) is the flow. */
@Component
@ConditionalOnProperty(name = "ekl.ai.enabled", havingValue = "true")
class DocumentCategoryScheduler {
    private final DocumentCategoryFlow categories;

    DocumentCategoryScheduler(DocumentCategoryFlow categories) {
        this.categories = categories;
    }

    @Scheduled(fixedDelayString = "${ekl.document-category.poll-ms:5000}")
    public void poll() {
        categories.runNext();
    }
}
