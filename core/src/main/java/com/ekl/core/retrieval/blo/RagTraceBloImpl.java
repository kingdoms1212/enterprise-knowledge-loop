// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
package com.ekl.core.retrieval.blo;

import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.RequestActor;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.auth.service.LoginService;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.retrieval.RagTrace;
import com.ekl.core.retrieval.dao.RagTraceDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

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
    private final LoginService login;
    private final AuthorizationService authorization;
    private final RagTraceDao dao;

    RagTraceBloImpl(LoginService login, AuthorizationService authorization, RagTraceDao dao) {
        this.login = login;
        this.authorization = authorization;
        this.dao = dao;
    }

    @Override
    public List<RagTrace.Summary> recent(RequestActor actor, String status, Integer limit) {
        var session = manager(actor);
        if (status != null && !STATUSES.contains(status)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        int size = limit == null ? 50 : limit;
        if (size < 1 || size > 200) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return dao.recent(session.organizationId(), status, size);
    }

    @Override
    public RagTrace.Detail detail(RequestActor actor, UUID id) {
        var session = manager(actor);
        var detail = dao.find(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var readable = new HashMap<UUID, Boolean>();
        var sources = dao.sources(id).stream().map(stored -> {
            boolean visible = readable.computeIfAbsent(stored.resource(), resource -> canRead(session, stored));
            return new RagTrace.Source(stored.stage(), stored.rank(), stored.score(), stored.keywordRank(),
                    stored.vectorRank(), stored.citationKey(), reference(stored.chunk()), stored.resourceType(), visible,
                    visible ? stored.title() : null, visible ? stored.versionNumber() : null,
                    visible ? snippet(stored.text()) : null, stored.graphHops());
        }).toList();
        dao.audit(session.organizationId(), session.accountId(), id);
        return new RagTrace.Detail(detail.summary(), detail.pipeline(), detail.policyEpoch(), detail.filterAclCount(),
                detail.stageMs(), detail.generationMode(), detail.flags(), detail.inputTokens(), detail.outputTokens(),
                sources);
    }

    private boolean canRead(SessionContext session, RagTrace.StoredSource source) {
        var decision = authorization.checkRead(session, source.resource(), source.resourceType());
        return decision.allowed() && !decision.emergency();
    }

    /** A short, stable reference that lets two traces be compared without exposing the chunk id. */
    private static String reference(UUID chunk) {
        return HexFormat.of().formatHex(LocalBlobStore.sha256(chunk.toString().getBytes(UTF_8))).substring(0, 10);
    }

    private static String snippet(String text) {
        if (text == null) return null;
        return text.length() <= SNIPPET ? text : text.substring(0, SNIPPET) + "…";
    }

    private SessionContext manager(RequestActor actor) {
        var session = login.current(actor);
        if (!authorization.hasRole(session, "MANAGE_PIPELINE", null)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return session;
    }
}
