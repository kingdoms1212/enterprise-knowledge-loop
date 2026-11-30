// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
package com.ekl.core.job;

import java.util.Map;
import java.util.UUID;

public final class DocumentIndexJob {
    private DocumentIndexJob() {
    }
    public record Source(UUID organization, UUID version, UUID acl, long revision, long epoch,
                         byte[] policyHash, UUID pipeline, String parsedSegments) {
    }

    public record Chunk(UUID id, int ordinal, String text, Map<String, Integer> locator) {
    }
}
