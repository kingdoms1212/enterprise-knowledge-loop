// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.acl.dao;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.session.SessionContext;

public interface PolicyChangeDao {
    Optional<Resource> find(UUID organization, UUID id);
    List<Resource> descendants(UUID organization, UUID id);
    List<PolicyChange.Folder> folders(UUID organization, UUID department);
    List<PolicyChange.Principal> principals(UUID organization);
    boolean principalExists(UUID organization, UUID principal);
    List<PolicyChange.Rule> rules(UUID acl);
    Set<PolicyChange.Rule> ancestorDenials(UUID organization, UUID parent);
    boolean denyEnabled(UUID organization);
    boolean emergencyRule(UUID acl);
    boolean sameScope(Resource source, Resource destination);
    UUID writeAcl(SessionContext session, List<PolicyChange.Rule> rules);
    void updatePolicy(Resource resource, UUID acl, UUID parent, String origin, boolean inherit, UUID direct, String reason);
    void move(Resource resource, UUID parent);
    void syncIndexes(UUID organization, List<UUID> changed);
    UUID propose(SessionContext session, Resource resource, String type, String hash, String payload, String reason);
    List<PolicyChange.Pending> pending(UUID organization);
    Optional<Proposal> lockProposal(UUID organization, UUID id);
    Optional<PolicyChange.Pending> proposalSummary(UUID organization, UUID id);
    Optional<UUID> person(UUID organization, UUID account);
    String overrideReason(UUID id);
    boolean authorIsPerson(UUID account, UUID person);
    void decide(SessionContext session, Proposal request, String state, String reason);
    void audit(SessionContext session, UUID resource, String type, String action, String reason);

    record Resource(UUID id, UUID organization, String type, UUID department, UUID acl, Long revision, long rowVersion,
                    Integer classification, UUID parent, String origin, boolean inherit, UUID directAcl, boolean blocked) {}

    record Proposal(UUID id, UUID resource, String type, byte[] hash, String payload, String reason, String state,
                    long version, UUID author) {}
}
