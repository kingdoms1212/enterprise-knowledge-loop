// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
package com.ekl.core.retrieval.blo;

import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.audit.AuditEvent;
import com.ekl.common.audit.dao.AuditDao;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.BadRequestException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.retrieval.RagTrace;
import com.ekl.core.retrieval.dao.RagTraceDao;
import com.ekl.framework.util.Hashes;
import org.springframework.stereotype.Component;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * The trace follows the same rule as search: a chunk's title and text are shown only when the viewer can read its
 * resource now. Who asked, the stages, positions and scores are visible to pipeline managers; the question itself
 * was never stored.
 */
@Component
class RagTraceBloImpl implements RagTraceBlo {
    private static final Set<String> STATUSES = Set.of("ANSWERED", "NO_EVIDENCE", "AI_UNAVAILABLE", "CITATION_FAILED",
            "DENIED", "TIMEOUT", "FAILED");
    private static final int SNIPPET = 280;
    private final AuditDao auditEvents;
    private final AuthorizationBlo authorization;
    private final RagTraceDao dao;

    RagTraceBloImpl(AuthorizationBlo authorization, RagTraceDao dao, AuditDao auditEvents) {
        this.auditEvents = auditEvents;
        this.authorization = authorization;
        this.dao = dao;
    }

    @Override
    public List<RagTrace.Summary> recent(SessionContext session, String status, Integer limit) {
        manager(session);
        if (status != null && !STATUSES.contains(status)) throw new BadRequestException();
        int size = limit == null ? 50 : limit;
        if (size < 1 || size > 200) throw new BadRequestException();
        return dao.recent(session.organizationId(), status, size);
    }

    @Override
    public RagTrace.Detail detail(SessionContext session, UUID id) {
        manager(session);
        var detail = dao.find(session.organizationId(), id)
                .orElseThrow(() -> new NotFoundException());
        var readable = new HashMap<UUID, Boolean>();
        java.util.function.BiPredicate<UUID, String> reads = (resource, type) -> readable.computeIfAbsent(resource,
                key -> canRead(session, resource, type));
        var paths = new HashMap<Integer, RagTrace.Path>();
        for (var stored : dao.paths(id)) paths.put(stored.rank(), path(stored, reads));
        var sources = dao.sources(id).stream().map(stored -> {
            boolean visible = reads.test(stored.resource(), stored.resourceType());
            var path = "RETRIEVED".equals(stored.stage()) ? paths.get(stored.rank()) : null;
            return new RagTrace.Source(stored.stage(), stored.rank(), stored.score(), stored.keywordRank(),
                    stored.vectorRank(), stored.citationKey(), reference(stored.chunk()), stored.resourceType(), visible,
                    visible ? stored.title() : null, visible ? stored.versionNumber() : null,
                    visible ? snippet(stored.text()) : null, stored.graphHops(), path);
        }).toList();
        audit(session.organizationId(), session.accountId(), id);
        return new RagTrace.Detail(detail.summary(), detail.pipeline(), detail.policyEpoch(), detail.filterAclCount(),
                detail.stageMs(), detail.generationMode(), detail.flags(), detail.inputTokens(), detail.outputTokens(),
                sources);
    }

    private boolean canRead(SessionContext session, UUID resource, String type) {
        var decision = authorization.checkRead(session, resource, type);
        return decision.allowed() && !decision.emergency();
    }

    /**
     * [S077] A path is shown with its names only when the viewer can read the seed, the candidate and the resource of
     * every relation on it. Otherwise nothing but its length is shown: not which concept links them, and not that a
     * particular hidden resource sits in between.
     */
    static RagTrace.Path path(RagTrace.StoredPath stored, java.util.function.BiPredicate<UUID, String> reads) {
        boolean complete = reads.test(stored.seedResource(), stored.seedType())
                && reads.test(stored.resource(), stored.resourceType())
                && stored.relations().stream().allMatch(relation -> reads.test(relation.resource(), relation.resourceType()));
        if (!complete) return new RagTrace.Path(false, null, null, null, null, stored.relations().size());
        return new RagTrace.Path(true, stored.seedTitle(), stored.via(),
                stored.relations().stream().map(RagTrace.StoredRelation::type).toList(), stored.reached(),
                stored.relations().size());
    }

    /** A short, stable reference that lets two traces be compared without exposing the chunk id. */
    private static String reference(UUID chunk) {
        return HexFormat.of().formatHex(Hashes.sha256(chunk.toString().getBytes(UTF_8))).substring(0, 10);
    }

    private static String snippet(String text) {
        if (text == null) return null;
        return text.length() <= SNIPPET ? text : text.substring(0, SNIPPET) + "…";
    }

    private SessionContext manager(SessionContext session) {
        if (!authorization.hasRole(session, "MANAGE_PIPELINE", null)) throw new ForbiddenException();
        return session;
    }

    private void audit(UUID organization, UUID actor, UUID request) {
        auditEvents.record(AuditEvent.allow(organization, actor, "RAG_TRACE_VIEW", "RAG_REQUEST", request)
                .request(request));
    }
}
