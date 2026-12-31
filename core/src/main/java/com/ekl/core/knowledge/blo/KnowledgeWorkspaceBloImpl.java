// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S013] 2026-11-29 출처 개정 시 지식을 숨기지 않고 재검토 표시
// [S018] 2026-11-29 지식 상신 회수
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.core.knowledge.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.acl.AuthorizedPage;
import com.ekl.framework.page.CursorPage;
import com.ekl.common.audit.ResourceAccessAudit;
import com.ekl.common.audit.blo.AuditBlo;
import com.ekl.core.knowledge.KnowledgeWorkspace;
import com.ekl.core.knowledge.dao.KnowledgeWorkspaceDao;
import org.springframework.stereotype.Component;

@Component
class KnowledgeWorkspaceBloImpl implements KnowledgeWorkspaceBlo {
    private static final String TYPE = "KNOWLEDGE_VERSION";
    private final KnowledgeWorkspaceDao dao;
    private final AuthorizationBlo authorization;
    private final AuditBlo audit;
    private final KnowledgeReviewBlo review;

    KnowledgeWorkspaceBloImpl(KnowledgeWorkspaceDao dao, AuthorizationBlo authorization, AuditBlo audit,
                              KnowledgeReviewBlo review) {
        this.dao = dao;
        this.authorization = authorization;
        this.audit = audit;
        this.review = review;
    }

    @Override
    public CursorPage<KnowledgeWorkspace.Row> drafts(SessionContext session, String cursor, int limit) {
        return AuthorizedPage.read(session, TYPE, cursor, limit, authorization,
                (after, batch) -> dao.candidates(session.organizationId(), session.accountId(), after, batch),
                scope -> sourcesReadable(session, scope.resourceId(), dao.liveSources(scope.resourceId()))
                        ? dao.row(scope) : Optional.empty());
    }

    @Override
    public CursorPage<KnowledgeWorkspace.Row> reviews(SessionContext session, String cursor, int limit) {
        return AuthorizedPage.read(session, TYPE, cursor, limit, authorization,
                (after, batch) -> dao.reviewCandidates(session.organizationId(), session.assignmentId(), after, batch),
                scope -> {
                    var step = review.step(session, scope.resourceId());
                    return step != null && step.canDecide()
                            && sourcesReadable(session, scope.resourceId(), dao.liveSources(scope.resourceId()))
                            ? dao.row(scope) : Optional.empty();
                });
    }

    @Override
    public KnowledgeWorkspace.Detail detail(SessionContext session, UUID version) {
        var access = authorization.checkRead(session, version, TYPE);
        var scope = access.scope();
        var sources = access.allowed() && !access.emergency() ? dao.liveSources(version) : List.<KnowledgeWorkspace.Source>of();
        var stored = access.allowed() && !access.emergency() && sourcesReadable(session, version, sources)
                ? dao.detail(scope).orElse(null) : null;
        var approval = stored == null ? null : review.step(session, version);
        if (stored != null && List.of("DRAFT", "REVIEW", "APPROVED").contains(stored.version().state())
                && !stored.author().equals(session.accountId()) && (approval == null || !approval.canDecide())) {
            stored = null;
        }
        var reason = access.emergency() ? "EMERGENCY_CONTEXT_REQUIRED"
                : access.allowed() && stored == null ? "SOURCE_READ_REQUIRED" : access.reasonCode();
        audit.recordAccess(new ResourceAccessAudit(session, access.personId(), version, TYPE,
                "READ", stored != null, reason, scope == null ? null : scope.policyRevision()));
        if (stored == null) {
            throw new NotFoundException();
        }
        boolean edit = "DRAFT".equals(stored.version().state()) && authorization.check(session, version, TYPE, "WRITE").allowed();
        boolean submit = "DRAFT".equals(stored.version().state()) && session.accountId().equals(stored.author())
                && sources.stream().allMatch(KnowledgeWorkspace.Source::current)
                && authorization.hasRole(session, "SUBMIT", stored.department())
                && authorization.check(session, version, TYPE, "SUBMIT").allowed();
        boolean withdraw = "REVIEW".equals(stored.version().state()) && session.accountId().equals(stored.author());
        boolean distribute = "PUBLISHED".equals(stored.version().state()) && authorization.hasRole(session, "DISTRIBUTE", null)
                && authorization.check(session, version, TYPE, "DISTRIBUTE").allowed();
        return new KnowledgeWorkspace.Detail(stored.version(), stored.body(), stored.rowVersion(), edit, submit, approval,
                sources, withdraw, distribute, dao.aiDraft(version).orElse(null));
    }

    private boolean sourcesReadable(SessionContext session, UUID version, List<KnowledgeWorkspace.Source> sources) {
        if (sources.isEmpty() || sources.size() != dao.sourceCount(version)) {
            return false;
        }
        return sources.stream().allMatch(source -> {
            var access = source.documentId() == null
                    ? authorization.checkRead(session, source.issueId(), "ISSUE")
                    : authorization.checkRead(session, source.documentId(), "DOCUMENT");
            return access.allowed() && !access.emergency();
        });
    }
}
