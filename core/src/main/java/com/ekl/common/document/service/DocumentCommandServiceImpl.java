// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.common.document.service;

import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.document.DocumentChange;
import com.ekl.framework.blo.CommandResult;
import com.ekl.common.document.blo.DocumentCommandBlo;
import com.ekl.framework.session.CurrentSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DocumentCommandServiceImpl implements DocumentCommandService {
    private final CurrentSession sessions;
    private final DocumentCommandBlo blo;

    DocumentCommandServiceImpl(DocumentCommandBlo blo, CurrentSession sessions) {
        this.sessions = sessions;
        this.blo = blo;
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public RegistrationPolicyPreview preview(RequestActor actor, DocumentChange.PolicyPreview input) {
        return blo.preview(sessions.current(actor), input);
    }

    @Override
    @Transactional
    public CommandResult create(RequestActor actor, String key, DocumentChange.Create input) {
        return blo.create(sessions.current(actor), key, input);
    }

    @Override
    @Transactional
    public CommandResult addVersion(RequestActor actor, UUID id, String key, Long version, DocumentChange.File file) {
        return blo.addVersion(sessions.current(actor), id, key, version, file);
    }

    @Override
    @Transactional
    public CommandResult publish(RequestActor actor, UUID id, UUID revision, String key, Long version) {
        return blo.publish(sessions.current(actor), id, revision, key, version);
    }

    @Override
    @Transactional
    public CommandResult unpublish(RequestActor actor, UUID id, UUID revision, Long expectedVersion) {
        return blo.unpublish(sessions.current(actor), id, revision, expectedVersion);
    }

    @Override
    @Transactional
    public CommandResult retire(RequestActor actor, UUID id, DocumentChange.Retire input) {
        return blo.retire(sessions.current(actor), id, input);
    }
}
