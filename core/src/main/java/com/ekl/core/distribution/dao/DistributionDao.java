// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: 배포 표와 하위 표의 유일한 쓰기 DAO
package com.ekl.core.distribution.dao;

import com.ekl.core.distribution.TargetDepartment;
import com.ekl.core.distribution.DistributionRecipient;
import com.ekl.core.distribution.LockedDistribution;
import com.ekl.core.distribution.DistributionMember;
import com.ekl.core.distribution.DistributionWork;
import com.ekl.core.distribution.DistributionSummary;
import com.ekl.framework.dao.TableDao;
import com.ekl.core.distribution.TargetDepartmentNode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.ekl.framework.session.SessionContext;

/**
 * The owner of distributions and their targets, state transitions, receipts and deliveries. Every write to those
 * tables is here; the delivery job queue rows are written by OutboxDao.
 */
public interface DistributionDao extends TableDao<DistributionSummary> {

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

    List<DistributionMember> members(UUID organization, List<UUID> departments);

    Optional<Integer> versionClassification(UUID organization, UUID version);

    Optional<DistributionWork> nextReady();

    boolean lockReady(DistributionWork work);

    List<DistributionRecipient> candidates(DistributionWork work);

    void deliver(DistributionWork work, DistributionRecipient recipient);

    void finish(DistributionWork work);

    void failRecipient(DistributionWork work, DistributionRecipient recipient, String error);






}
