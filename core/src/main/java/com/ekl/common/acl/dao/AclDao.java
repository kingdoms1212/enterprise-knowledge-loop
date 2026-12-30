// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: 자원 정책·범위 값·보호 자원 장부의 유일한 쓰기 DAO
package com.ekl.common.acl.dao;

import com.ekl.common.acl.TemplatePolicy;
import com.ekl.common.acl.PolicyRegistrationTemplate;
import com.ekl.common.acl.EmergencyAccessTarget;
import com.ekl.common.acl.AclResource;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.AclPolicy;
import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.framework.dao.TableDao;

/**
 * The owner of resource policies ({@code iam.resource_policies}), their scope values and the secured resource
 * ledger ({@code iam.secured_resources}): registration, template and ACL changes, moves between departments and
 * policy locks. Every audit of those changes is written by the calling BLO through the audit DAO.
 */
public interface AclDao extends TableDao<AclPolicy> {

    void registerResource(ResourcePolicyRegistration registration);

    boolean inherit(ResourcePolicyRegistration registration);

    void assignTemplate(ResourcePolicyRegistration registration, PolicyRegistrationTemplate template, UUID acl, byte[] hash);

    Optional<TemplatePolicy> lockTemplatePolicy(UUID organizationId, UUID resourceId);

    void replaceAcl(ResourcePolicyRegistration registration, UUID acl, byte[] hash);

    /** Switches owner department, template and ACL of an existing template-origin policy in one update. */
    void moveTemplate(ResourcePolicyRegistration registration, PolicyRegistrationTemplate template, UUID acl, byte[] hash);

    void updatePolicy(UUID resource, UUID acl, UUID parent, String origin, boolean inherit, UUID direct, String reason);

    /** Locks the resource policy row; the caller already holds the organization gate. */
    Optional<EmergencyAccessTarget> lockTarget(UUID organization, UUID resource);

    Optional<UUID> policyAcl(UUID organization, UUID resource);

    /** Moves policies of resources owned by {@code source} into {@code successor} (department succession items). */
    void transferBySuccession(UUID event, UUID successor);

    /** Policies the department owns (resource, revision, classification), for a succession impact. */
    List<AclResource> ownedBy(UUID organization, UUID department);

    /** One step newer after a change of the resource's own row (folder rename): same version check as the row. */
    void touch(UUID resource, long expectedVersion);

}
