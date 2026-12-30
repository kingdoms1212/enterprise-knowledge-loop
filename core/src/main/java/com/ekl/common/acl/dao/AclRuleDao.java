// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: ACL 규칙 묶음과 규칙(iam.acls·iam.aces)의 유일한 쓰기 DAO
package com.ekl.common.acl.dao;

import com.ekl.common.acl.EmergencyAccessEntry;
import java.util.List;
import java.util.UUID;

import com.ekl.common.acl.PolicyChange;
import com.ekl.framework.session.SessionContext;

/**
 * The owner of ACL rule sets ({@code iam.acls}) and their rules ({@code iam.aces}). A rule set is stored once per
 * organization and canonical content, so writing the same rules again returns the same id.
 */
public interface AclRuleDao {
    /** The rule set with this canonical content, added when it is not stored yet. */
    UUID store(UUID organization, UUID actor, String canonical, byte[] hash);

    /** A rule valid from the start of time (registration rules). */
    void addRule(UUID acl, UUID principal, String action, String effect, UUID actor);

    /** The rule set of an edited ACL (ACL-EDIT-v1 hash of the rules). */
    UUID writeAcl(SessionContext session, List<PolicyChange.Rule> rules);

    /** The rule set with emergency rows (ACL-EMERGENCY-v1 hash of the entries). */
    UUID writeEmergencyAcl(UUID organization, UUID actor, List<EmergencyAccessEntry> entries);

    /** All rows of the ACL, emergency rows included. */
    List<EmergencyAccessEntry> entries(UUID acl);
}
