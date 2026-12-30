// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S019] 2026-11-29 조직 승계 시 폐지 부서 규칙을 승계 부서로 이관
package com.ekl.common.organization.dao;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.common.organization.DepartmentSuccession;

public interface DepartmentSuccessionDao {
    List<DepartmentSuccession.Department> departments(UUID organization);
    List<DepartmentSuccession.Event> events(UUID organization);
    Optional<DepartmentSuccession.Event> find(UUID organization, UUID id);
    boolean eligible(UUID organization, UUID source, UUID successor);
    UUID create(SessionContext session, DepartmentSuccession.Create input);
    List<Resource> resources(UUID organization, UUID owner);
    List<Approval> approvals(UUID event);
    void approve(SessionContext session, UUID event, String kind, String comment);
    void transition(SessionContext session, UUID event, String state, Integer count, Integer highClass, String hash);
    boolean inEffect(UUID event);
    void apply(SessionContext session, DepartmentSuccession.Event event);
    List<UUID> transferred(UUID event);
    java.util.Optional<UUID> departmentPrincipal(UUID organization, UUID department);
    UUID ensureDepartmentPrincipal(UUID organization, UUID department);
    List<DepartmentSuccession.Item> items(UUID organization, UUID event);
    void audit(SessionContext session, UUID id, String action);

    record Resource(UUID id, long revision, Integer classification) {}
    record Approval(UUID person, String kind) {}
}
