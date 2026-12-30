// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
package com.ekl.common.document.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.document.DocumentChange;
import com.ekl.framework.blo.CommandResult;

public interface DocumentCommandService {
    RegistrationPolicyPreview preview(RequestActor actor, DocumentChange.PolicyPreview input);
    CommandResult create(RequestActor actor, String key, DocumentChange.Create input);

    CommandResult addVersion(RequestActor actor, UUID id, String key, Long version, DocumentChange.File file);

    CommandResult publish(RequestActor actor, UUID id, UUID revision, String key, Long version);

    CommandResult unpublish(RequestActor actor, UUID id, UUID revision, Long expectedVersion);

    CommandResult retire(RequestActor actor, UUID id, DocumentChange.Retire input);
}
