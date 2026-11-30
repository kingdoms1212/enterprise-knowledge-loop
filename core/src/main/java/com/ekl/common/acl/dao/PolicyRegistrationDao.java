// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.common.acl.dao;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourcePolicyRegistration;

public interface PolicyRegistrationDao {
    boolean activeDepartment(UUID organizationId, UUID departmentId);
    boolean denyEnabled(UUID organizationId);
    Optional<UUID> departmentPrincipal(UUID organizationId, UUID departmentId);
    Optional<Template> template(ResourcePolicyRegistration registration);
    List<Rule> rules(ResourcePolicyRegistration registration, UUID template);
    Optional<FolderPolicy> inheritedPolicy(ResourcePolicyRegistration registration);
    List<Rule> currentRules(UUID acl);
    UUID acl(ResourcePolicyRegistration registration, String canonical, byte[] hash);
    void insertRule(ResourcePolicyRegistration registration, UUID acl, Rule rule);
    void registerResource(ResourcePolicyRegistration registration);
    boolean inherit(ResourcePolicyRegistration registration);
    void assignTemplate(ResourcePolicyRegistration registration, Template template, UUID acl, byte[] hash);
    Optional<TemplatePolicy> lockTemplatePolicy(UUID organizationId, UUID resourceId);
    Optional<Template> templateById(UUID organizationId, UUID templateId);
    void replaceAcl(ResourcePolicyRegistration registration, UUID acl, byte[] hash);
    /** Switches owner department, template and ACL of an existing template-origin policy in one update. */
    void moveTemplate(ResourcePolicyRegistration registration, Template template, UUID acl, byte[] hash);

    record TemplatePolicy(String resourceType, UUID department, Integer classification, UUID templateId,
                          UUID acl, String origin) {
    }

    record Template(UUID id, long revision, String sharing, String departmentMode, String customerMode,
                    String projectMode, boolean inherit, String name) {
    }

    record FolderPolicy(UUID acl, String name, int classification, String sharing) {
    }

    record Rule(UUID principal, String action, String effect) {
    }
}
