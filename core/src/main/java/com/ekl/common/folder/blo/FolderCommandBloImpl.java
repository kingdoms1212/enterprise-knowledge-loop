// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 CommandBlo.locked 한 곳으로
package com.ekl.common.folder.blo;

import com.ekl.common.folder.LockedFolder;
import java.util.UUID;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.folder.FolderChange;
import com.ekl.common.acl.dao.AclDao;
import com.ekl.common.folder.dao.FolderDao;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.CommandLock;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

@Component
class FolderCommandBloImpl implements FolderCommandBlo {
    private final AuthorizationBlo auth;
    private final PolicyRegistrationBlo policies;
    private final FolderDao dao;
    private final AclDao policyRows;
    private final CommandBlo commands;

    FolderCommandBloImpl(AuthorizationBlo auth, PolicyRegistrationBlo policies,
                         FolderDao dao, AclDao policyRows, CommandBlo commands) {
        this.auth = auth;
        this.policies = policies;
        this.dao = dao;
        this.policyRows = policyRows;
        this.commands = commands;
    }

    @Override
    public CommandResult create(SessionContext session, String key, FolderChange.Create input) {
        var name = CommandRules.required(input.name(), 255);
        if (input.department() == null || (input.parent() != null && input.classification() != null)) {
            throw new UnprocessableException();
        }
        requireManager(session, input.department());
        commands.lockWork(session.organizationId());
        if (input.parent() != null) {
            findManagedFolder(session, input.parent());
        }
        return commands.once(session, "POST /document-folders", key,
                CommandRules.digest(input.department(), input.parent(), name, input.classification()), 201, () -> {
                    var id = UUID.randomUUID();
                    policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), id,
                            "FOLDER", input.department(), input.classification(), input.parent()));
                    try {
                        dao.add(session.organizationId(), id, input.department(), input.parent(), name, session.accountId());
                    } catch (DuplicateKeyException exception) {
                        throw new ConflictException();
                    }
                    return new CommandResult(id, null, 0L);
                });
    }

    @Override
    public CommandResult rename(SessionContext session, UUID id, FolderChange.Rename input) {
        var folder = commands.locked(session, CommandLock.WORK, () -> lockRow(session, id),
                found -> requireManaged(session, id, found), LockedFolder::version, input.expectedVersion());
        try {
            dao.rename(id, CommandRules.required(input.name(), 255));
            policyRows.touch(id, folder.version());
        } catch (DuplicateKeyException exception) {
            throw new ConflictException();
        }
        return new CommandResult(id, null, folder.version() + 1);
    }

    @Override
    public void archive(SessionContext session, UUID id) {
        commands.lockOrganization(session.organizationId());
        findManagedFolder(session, id);
        if (!dao.archiveEmpty(id, session.accountId())) {
            throw new ConflictException();
        }
        commands.bumpPolicyEpoch(session.organizationId());
    }

    private LockedFolder findManagedFolder(SessionContext session, UUID id) {
        var folder = lockRow(session, id);
        requireManaged(session, id, folder);
        return folder;
    }

    private LockedFolder lockRow(SessionContext session, UUID id) {
        return dao.lock(session.organizationId(), id).orElseThrow(NotFoundException::new);
    }

    private void requireManaged(SessionContext session, UUID id, LockedFolder folder) {
        if (!auth.check(session, id, "FOLDER", "DOCUMENT_MANAGE").allowed()) {
            throw new NotFoundException();
        }
        requireManager(session, folder.department());
    }

    private void requireManager(SessionContext session, UUID department) {
        if (!auth.hasRole(session, "DOCUMENT_MANAGE", department)) {
            throw new ForbiddenException();
        }
    }
}
