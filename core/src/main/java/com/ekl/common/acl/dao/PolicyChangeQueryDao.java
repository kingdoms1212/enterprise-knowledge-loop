// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 정책 변경 화면·계획에 쓰는 조회만(쓰기는 각 표의 소유 DAO)
package com.ekl.common.acl.dao;

import com.ekl.common.acl.PolicyChangeResource;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;

/** Reads of a policy change: the resource tree, folders, principals and ACL rules. */
public interface PolicyChangeQueryDao {

    Optional<PolicyChangeResource> find(UUID organization, UUID id);

    List<PolicyChangeResource> descendants(UUID organization, UUID id);

    List<PolicyChange.Folder> folders(UUID organization, UUID department);

    List<PolicyChange.Principal> principals(UUID organization);

    boolean principalExists(UUID organization, UUID principal);

    List<PolicyChange.Rule> rules(UUID acl);

    Set<PolicyChange.Rule> ancestorDenials(UUID organization, UUID parent);

    boolean denyEnabled(UUID organization);

    boolean emergencyRule(UUID acl);

    boolean sameScope(PolicyChangeResource source, PolicyChangeResource destination);

    Optional<UUID> person(UUID organization, UUID account);

    String overrideReason(UUID id);

    boolean authorIsPerson(UUID account, UUID person);

}
