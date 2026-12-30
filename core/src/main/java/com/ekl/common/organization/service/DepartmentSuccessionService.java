// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.organization.service;

import java.util.List;
import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.organization.DepartmentSuccession;

public interface DepartmentSuccessionService {
    DepartmentSuccession.Dashboard list(RequestActor actor);
    CommandResult create(RequestActor actor, String key, DepartmentSuccession.Create input);
    DepartmentSuccession.Event preview(RequestActor actor, UUID id, DepartmentSuccession.Change input);
    DepartmentSuccession.Event approve(RequestActor actor, UUID id, DepartmentSuccession.Approval input);
    DepartmentSuccession.Event apply(RequestActor actor, UUID id, DepartmentSuccession.Change input);
    DepartmentSuccession.Event cancel(RequestActor actor, UUID id, DepartmentSuccession.Change input);
    List<DepartmentSuccession.Item> items(RequestActor actor, UUID id);
}
