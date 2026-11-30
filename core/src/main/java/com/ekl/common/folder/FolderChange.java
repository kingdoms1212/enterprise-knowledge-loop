// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.common.folder;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class FolderChange {
    private FolderChange() {
    }

    public record Create(@JsonProperty("owner_department_id") UUID department,
                         @JsonProperty("parent_id") UUID parent, String name,
                         @JsonProperty("classification_level") Integer classification) {
    }

    public record Rename(String name, @JsonProperty("expected_version") Long expectedVersion) {
    }
}
