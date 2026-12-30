// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.acl.dao;

import com.ekl.common.acl.PolicyChangeProposal;
import com.ekl.common.acl.PolicyChangeResource;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.session.SessionContext;

public interface PolicyChangeDao {
    UUID propose(SessionContext session, PolicyChangeResource resource, String type, String hash, String payload, String reason);
    List<PolicyChange.Pending> pending(UUID organization);
    Optional<PolicyChangeProposal> lockProposal(UUID organization, UUID id);
    Optional<PolicyChange.Pending> proposalSummary(UUID organization, UUID id);
    void decide(SessionContext session, PolicyChangeProposal request, String state, String reason);

}
