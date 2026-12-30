// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
package com.ekl.common.acl.service;

import java.util.List;
import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.common.acl.PolicyChange;

public interface PolicyChangeService {
    PolicyChange.View view(RequestActor actor, String kind, UUID id);
    PolicyChange.Preview preview(RequestActor actor, String kind, UUID id, PolicyChange.Edit edit);
    PolicyChange.Result apply(RequestActor actor, String kind, UUID id, PolicyChange.Apply request);
    PolicyChange.Result move(RequestActor actor, String kind, UUID id, PolicyChange.Move request);
    List<PolicyChange.Pending> pending(RequestActor actor);
    PolicyChange.Pending decide(RequestActor actor, UUID id, PolicyChange.Decision input);
}
