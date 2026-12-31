// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.common.acl.blo;

import com.ekl.common.acl.NoReaderRow;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.NoReader;
import com.ekl.common.acl.dao.NoReaderDao;
import com.ekl.common.acl.dao.NoReaderQueryDao;
import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.BusinessException;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import org.springframework.stereotype.Component;

/**
 * CR86: detection runs when an ACL is replaced, when an organization change is applied and once a day, never when the
 * list opens. A resource has a reader when at least one active assignment passes the normal READ check (emergency
 * access does not count). Readers coming back close the alert as READERS_RESTORED.
 */
@Component
class NoReaderBloImpl implements NoReaderBlo {
    private static final Set<String> RESOLUTIONS = Set.of("SUCCESSION", "POLICY_CHANGE", "RETIRED");
    private final AuthorizationBlo auth;
    private final CommandBlo commands;
    private final NoReaderDao dao;
    private final NoReaderQueryDao queries;
    private final AuditDao audit;

    NoReaderBloImpl(AuthorizationBlo auth, CommandBlo commands, NoReaderDao dao, NoReaderQueryDao queries,
                    AuditDao audit) {
        this.auth = auth;
        this.commands = commands;
        this.dao = dao;
        this.queries = queries;
        this.audit = audit;
    }

    @Override
    public int check(UUID organization, List<UUID> resources, String detectedBy, UUID sourceEvent) {
        var readers = new HashMap<Integer, List<SessionContext>>();
        int opened = 0;
        for (var resource : resources) {
            var readable = readable(organization, resource, readers);
            if (readable == null) continue;
            boolean open = dao.openAlert(organization, resource);
            if (!readable && !open) {
                dao.open(organization, resource, detectedBy, sourceEvent);
                opened++;
            } else if (readable && open) {
                dao.restore(resource);
            }
        }
        return opened;
    }

    /** null when the resource is out of scope (disposed, blocked or without a classification). */
    private Boolean readable(UUID organization, UUID resource, Map<Integer, List<SessionContext>> readers) {
        var level = queries.classification(organization, resource).orElse(null);
        if (level == null) return null;
        var candidates = readers.computeIfAbsent(level, key -> queries.candidateReaders(organization, key));
        return candidates.stream().anyMatch(subject -> {
            var access = auth.check(subject, resource, "DOCUMENT", "READ");
            return access.allowed() && !access.emergency();
        });
    }

    @Override
    public List<UUID> organizations() {
        return queries.organizations();
    }

    @Override
    public int daily(UUID organization) {
        return dao.tryDailyLock(organization) ? check(organization, queries.documents(organization), "DAILY_CHECK", null) : 0;
    }

    @Override
    public List<NoReader.Item> list(SessionContext session) {
        boolean emergency = auth.hasRole(session, "EMERGENCY_ACCESS_REQUEST", null);
        return dao.openAlerts(session.organizationId()).stream().filter(row -> manages(session, row)).map(row -> {
            var access = auth.checkRead(session, row.resourceId(), row.resourceType());
            var title = access.allowed() && !access.emergency() ? queries.title(row.resourceId()).orElse(null) : null;
            return new NoReader.Item(row.id(), row.resourceId(), row.resourceType(), row.ownerDepartment(),
                    row.classification(), row.detectedBy(), row.detectedAt(), title, emergency);
        }).toList();
    }

    @Override
    public CommandResult resolve(SessionContext session, UUID id, NoReader.Resolve input) {
        commands.lockWork(session.organizationId());
        var row = dao.lock(session.organizationId(), id).orElseThrow(this::missing);
        if (!manages(session, row)) throw missing();
        if (input == null || !RESOLUTIONS.contains(input.resolution())) throw invalid();
        var note = input.note() == null || input.note().isBlank() ? null : CommandRules.required(input.note(), 2000);
        boolean applied = "RETIRED".equals(input.resolution()) ? queries.disposed(row.resourceId())
                : Boolean.TRUE.equals(readable(session.organizationId(), row.resourceId(), new HashMap<>()));
        if (!applied) throw new ConflictException();
        dao.resolve(id, input.resolution(), session.accountId(), note);
        audit.record(AuditEvent.allow(session.organizationId(), session.accountId(), "NO_READER_RESOLVED",
                row.resourceType(), row.resourceId()).reason(input.resolution()));
        return new CommandResult(id, null, null);
    }

    private boolean manages(SessionContext session, NoReaderRow row) {
        return auth.hasRole(session, "MANAGE_POLICY", null)
                || (row.ownerDepartmentId() != null && auth.hasRole(session, "DOCUMENT_MANAGE", row.ownerDepartmentId()))
                || (row.ownerParentId() != null && auth.hasRole(session, "DOCUMENT_MANAGE", row.ownerParentId()));
    }

    private BusinessException missing() { return new NotFoundException(); }
    private BusinessException invalid() { return new UnprocessableException(); }
}
