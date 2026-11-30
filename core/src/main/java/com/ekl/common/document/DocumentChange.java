// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
package com.ekl.common.document;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class DocumentChange {
    public record PolicyPreview(@JsonProperty("owner_department_id") UUID department,
                                @JsonProperty("classification_level") Integer classification,
                                @JsonProperty("folder_id") UUID folder) {
    }
    private DocumentChange() {
    }

    public record File(String name, byte[] bytes) {
    }

    public record Create(String title, UUID department, UUID folder, Integer classification, File file) {
    }

    public record Retire(String reason, @JsonProperty("expected_version") Long expectedVersion) {
    }

    public record Publish(@JsonProperty("expected_version") Long expectedVersion) {
    }
}
