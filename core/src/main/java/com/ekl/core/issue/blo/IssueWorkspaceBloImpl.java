// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.core.issue.blo;

import com.ekl.core.issue.DetailRow;
import com.ekl.core.issue.RawInput;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.acl.AuthorizedPage;
import com.ekl.framework.page.CursorPage;
import com.ekl.common.support.blob.BlobStore;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.common.audit.blo.AuditBlo;
import com.ekl.core.issue.IssueWorkspace;
import com.ekl.core.issue.dao.IssueWorkspaceDao;
import com.ekl.framework.util.Hashes;
import org.springframework.stereotype.Component;

/**
 * One issue from intake to close (ADR18). The cleaned text is the default view, the raw text needs READ_RAW, and
 * links to other issues are shown only when the reader can also read the other issue (CR94).
 */
@Component
class IssueWorkspaceBloImpl implements IssueWorkspaceBlo {
    private static final String TYPE = "ISSUE";
    private static final Set<String> TRIAGE_READY = Set.of("ANALYZED", "ANALYSIS_FAILED");
    private static final int SIMILAR_POOL = 500;
    private static final int SIMILAR_LIMIT = 5;
    private final IssueWorkspaceDao dao;
    private final AuthorizationBlo authorization;
    private final AuditBlo audit;
    private final BlobStore blobs;

    IssueWorkspaceBloImpl(IssueWorkspaceDao dao, AuthorizationBlo authorization, AuditBlo audit,
                          BlobStore blobs) {
        this.dao = dao;
        this.authorization = authorization;
        this.audit = audit;
        this.blobs = blobs;
    }

    @Override
    public CursorPage<IssueWorkspace.Row> list(SessionContext session, String cursor, int limit) {
        return AuthorizedPage.filtered(session, cursor, limit, authorization,
                (read, after, size) -> dao.page(session.organizationId(), read, after, size), IssueWorkspace.Row::id);
    }

    @Override
    public Optional<IssueWorkspace.Detail> find(SessionContext session, UUID id) {
        var access = authorization.checkRead(session, id, TYPE);
        var scope = access.scope();
        var detail = access.allowed() && !access.emergency()
                ? dao.findDetail(scope).map(row -> detail(session, id, row))
                : Optional.<IssueWorkspace.Detail>empty();
        var reason = access.emergency() ? "EMERGENCY_CONTEXT_REQUIRED" : access.reasonCode();
        audit.recordAccess(new ResourceAccessAudit(session, access.personId(), id, TYPE, "READ",
                detail.isPresent(), reason, scope == null ? null : scope.policyRevision()));
        return detail;
    }

    private IssueWorkspace.Detail detail(SessionContext session, UUID id, DetailRow row) {
        var state = row.issue().state();
        boolean closed = "CLOSED".equals(state);
        boolean triaged = row.departmentId() != null;
        boolean decides = triaged && authorization.hasRole(session, "DECIDE", row.departmentId())
                && authorization.check(session, id, TYPE, "DECIDE").allowed();
        boolean triages = !triaged && authorization.hasRole(session, "VOICE_TRIAGE", null);
        var links = dao.links(session.organizationId(), id).stream().filter(link -> readable(session, link.issueId()))
                .toList();
        return new IssueWorkspace.Detail(row.issue(), row.cleanText(), row.productCode(), row.urgencyHint(),
                row.rowVersion(), readableReferences(session, row.proposal()), row.department(), row.type(), row.urgency(), row.closeNote(),
                row.decision(), row.outcome(), links, row.pendingTasks(), row.knowledgeRequested(),
                triages && TRIAGE_READY.contains(state), authorization.check(session, id, TYPE, "READ_RAW").allowed(),
                decides && !closed, (decides || triages) && !closed,
                closed && session.accountId().equals(row.handler())
                        && (row.outcome() != null || "NO_REPLY_NEEDED".equals(row.issue().closeType()))
                        && authorization.hasRole(session, "CREATE", row.departmentId()) && decides);
    }

    /** A suggested reference is shown only when this reader may open it now (V13: no union of permissions). */
    private IssueWorkspace.Proposal readableReferences(SessionContext session, IssueWorkspace.Proposal proposal) {
        if (proposal == null || proposal.references().isEmpty()) return proposal;
        var ids = proposal.references().stream().map(IssueWorkspace.Reference::id).toList();
        var readable = authorization.readableScopes(session, ids, "KNOWLEDGE_VERSION").keySet();
        var titles = dao.knowledgeTitles(session.organizationId(), ids.stream().filter(readable::contains).toList());
        var byId = new java.util.HashMap<UUID, IssueWorkspace.Reference>();
        titles.forEach(reference -> byId.put(reference.id(), reference));
        return proposal.withReferences(ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList());
    }

    private boolean readable(SessionContext session, UUID id) {
        var access = authorization.checkRead(session, id, TYPE);
        return access.allowed() && !access.emergency();
    }

    @Override
    public Optional<IssueWorkspace.Raw> raw(SessionContext session, UUID id) {
        var clean = authorization.checkRead(session, id, TYPE);
        var access = authorization.check(session, id, TYPE, "READ_RAW");
        var scope = access.scope();
        Optional<IssueWorkspace.Raw> payload = Optional.empty();
        String reason = access.reasonCode();
        if (clean.allowed() && !clean.emergency() && access.allowed() && !access.emergency()) {
            payload = dao.rawInput(scope).flatMap(this::readOriginal);
            if (payload.isEmpty()) reason = "ISSUE_RAW_UNAVAILABLE";
        } else if (!clean.allowed() || clean.emergency()) {
            reason = "ISSUE_READ_REQUIRED";
        }
        audit.recordAccess(new ResourceAccessAudit(session, access.personId(), id, TYPE, "READ_RAW",
                payload.isPresent(), reason, scope == null ? null : scope.policyRevision()));
        return payload;
    }

    private Optional<IssueWorkspace.Raw> readOriginal(RawInput input) {
        try {
            var bytes = blobs.read(input.blob(), 400_000);
            if (!MessageDigest.isEqual(input.checksum(), Hashes.sha256(bytes))) return Optional.empty();
            var original = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            return Optional.of(new IssueWorkspace.Raw(input.title(), original));
        } catch (IOException | IllegalArgumentException failure) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<List<IssueWorkspace.Similar>> similar(SessionContext session, UUID id) {
        var access = authorization.checkRead(session, id, TYPE);
        if (!access.allowed() || access.emergency()) return Optional.empty();
        var base = dao.findDetail(access.scope());
        if (base.isEmpty()) return Optional.empty();
        var target = new IssueSimilarityText(base.get().issue().title(), base.get().cleanText());
        if (target.isEmpty()) return Optional.of(List.of());
        var scored = dao.similarPool(session.organizationId(), id, SIMILAR_POOL).stream()
                .map(input -> Map.entry(input.row(),
                        IssueSimilarity.score(target, new IssueSimilarityText(input.row().title(), input.text()))))
                .filter(entry -> entry.getValue() >= IssueSimilarity.MEDIUM)
                .sorted(Map.Entry.<IssueWorkspace.Row, Double>comparingByValue().reversed())
                .toList();
        var result = new ArrayList<IssueWorkspace.Similar>();
        for (var entry : scored) {
            if (result.size() == SIMILAR_LIMIT) break;
            if (!readable(session, entry.getKey().id())) continue;
            result.add(new IssueWorkspace.Similar(entry.getKey(),
                    entry.getValue() >= IssueSimilarity.HIGH ? "HIGH" : "MEDIUM"));
        }
        return Optional.of(result);
    }

    @Override
    public IssueWorkspace.Capabilities capabilities(SessionContext session) {
        return new IssueWorkspace.Capabilities(authorization.hasRole(session, "VOICE_INTAKE_CREATE", null),
                authorization.hasRole(session, "VOICE_INTAKE_IMPORT", null),
                authorization.hasRole(session, "VOICE_TRIAGE", null));
    }
}
