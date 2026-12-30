// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.common.acl.blo;

import java.util.List;
import java.util.UUID;
import com.ekl.framework.session.RequestActor;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.acl.PolicyChange;

public interface PolicyChangeBlo {
    PolicyChange.View view(SessionContext session, String kind, UUID id);
    PolicyChange.Preview preview(SessionContext session, String kind, UUID id, PolicyChange.Edit edit);
    PolicyChange.Result apply(SessionContext session, String kind, UUID id, PolicyChange.Apply request);
    PolicyChange.Result move(SessionContext session, String kind, UUID id, PolicyChange.Move request);
    List<PolicyChange.Pending> pending(SessionContext session);
    PolicyChange.Pending decide(SessionContext session, UUID id, PolicyChange.Decision input);
}
