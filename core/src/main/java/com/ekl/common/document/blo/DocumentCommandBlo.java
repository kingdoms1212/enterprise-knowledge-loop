// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.common.document.blo;

import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.document.DocumentChange;
import com.ekl.framework.blo.CommandResult;

public interface DocumentCommandBlo {
    RegistrationPolicyPreview preview(SessionContext session, DocumentChange.PolicyPreview input);
    CommandResult create(SessionContext session, String key, DocumentChange.Create input);

    CommandResult addVersion(SessionContext session, UUID id, String key, Long version, DocumentChange.File file);

    CommandResult publish(SessionContext session, UUID id, UUID revision, String key, Long version);

    CommandResult unpublish(SessionContext session, UUID id, UUID revision, Long expectedVersion);

    CommandResult retire(SessionContext session, UUID id, DocumentChange.Retire input);
}
