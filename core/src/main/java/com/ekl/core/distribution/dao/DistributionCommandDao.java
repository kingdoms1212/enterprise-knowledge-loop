// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
package com.ekl.core.distribution.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;

public interface DistributionCommandDao {
    Optional<Long> lockPublishedVersion(UUID organization, UUID version);
    boolean withinApprovedDepartment(UUID organization, UUID version, UUID department);
    void create(UUID id, UUID version, UUID actor, String reason, boolean acknowledgementRequired);
    void createAuto(UUID id, UUID version, UUID actor, String reason);
    Optional<UUID> plannedAuto(UUID version);
    void addTarget(UUID id, UUID version, UUID department);

    /** A target row with its rule: include sub-departments, or exclude this department and its sub-departments. */
    void addTarget(UUID id, UUID version, UUID department, boolean includeDescendants, boolean excluded);

    /** Active departments of the organization for choosing targets (names only, no people). */
    List<TargetDepartmentNode> departments(UUID organization);
    void enqueuePlan(UUID id, UUID actor);
    Optional<LockedDistribution> lock(UUID organization, UUID id);
    boolean canRetry(UUID id);
    void bumpRevision(UUID id, long revision);
    Optional<UUID> lockReceipt(SessionContext session, UUID id);
    OffsetDateTime acknowledge(UUID id, UUID account);
    void withdrawVersion(UUID organization, UUID version, UUID actor);

    /** Active departments of the roots (with active descendants when asked), minus excluded subtrees. */
    List<TargetDepartment> expand(UUID organization, List<UUID> roots, boolean descendants, List<UUID> excluded);

    List<Member> members(UUID organization, List<UUID> departments);

    Optional<Integer> versionClassification(UUID organization, UUID version);

    record TargetDepartmentNode(UUID id, String name, UUID parentId) {
    }

    record TargetDepartment(UUID id, String name) {
    }

    record Member(SessionContext context, UUID departmentId, Integer clearance) {
    }

    record LockedDistribution(UUID version, String state, long revision) {
    }
}
