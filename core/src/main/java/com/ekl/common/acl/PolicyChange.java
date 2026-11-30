// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.acl;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public final class PolicyChange {
    private PolicyChange() {}

    public record Rule(UUID principalId, String action, String effect, OffsetDateTime validFrom, OffsetDateTime expiresAt) {}

    public record Principal(UUID id, String label, String kind) {}

    public record Folder(UUID id, String name) {}

    public record View(long version, long rowVersion, String origin, boolean canEdit, List<Rule> rules,
                       List<Principal> principals, List<Folder> destinations) {}

    public record Edit(List<Rule> add, List<Rule> remove, Boolean detach) {}

    public record Apply(Edit edit, String reason, @JsonProperty("preview_hash") String previewHash,
                        @JsonProperty("expected_version") Long version) {}

    public record Move(@JsonProperty("target_folder_id") UUID folder, @JsonProperty("keep_override") Boolean keepOverride,
                       String reason, @JsonProperty("expected_version") Long version) {}

    public record Preview(String direction, String hash, long version, int folders, int documents,
                          int inheritedExceptions, int independentOverrides) {}

    public record Result(UUID id, UUID requestId, long version) {}

    public record Decision(String decision, String reason, @JsonProperty("expected_version") Long version) {}

    public record Pending(UUID id, UUID resourceId, String type, String reason, String state, long version,
                          OffsetDateTime createdAt, Edit edit, Move move) {}
}
