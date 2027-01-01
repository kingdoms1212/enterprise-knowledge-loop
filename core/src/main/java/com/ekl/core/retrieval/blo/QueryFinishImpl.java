// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S025] 2026-11-29 남은 Case 이름을 이슈로 정리
// [S040] 2026-12-02 AI 서비스 MODEL 생성과 Core–AI 서명 연동
// [S046] 2026-12-08 임베딩·재정렬 실제 모델 연동
// [S050] 2026-12-08 검색 권한 계산을 ACL OID 집합(SearchFilter)으로 변경
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S056] 2026-12-09 답변 생성을 조직 잠금·DB 트랜잭션 밖으로 분리
// [S057] 2026-12-09 생성 단계 프롬프트 인젝션 평가(INJECTION 묶음)
// [S061] 2026-12-10 GraphRAG: 검색 결과에서 지식그래프를 따라 후보 확장(권한 필터 안에서만)
// [S069] 2026-12-26 임베딩·형태소·재정렬 호출도 조직 잠금·DB 트랜잭션 밖으로, 권한 판 번호가 바뀌면 한 번 다시 검색
// [S070] 2026-12-26 서버 여러 대일 때 생성 칸을 서버 전체 기준으로 셈
// [S074] 2026-12-28 답변 속 내부 링크(문서·지식 상세)를 응답 전에 묻는 사람의 권한으로 다시 확인
// [S076] 2026-12-28 VOC 처리 도우미 검색 도구: 같은 권한 필터·재확인, 생성 없이
// [S083] 2026-12-30 행동을 묻는 질문에 절차 문서 자리 보장(카테고리는 필터가 아니라 우선순위)
// [S090] 2026-12-30 질의 BLO를 단계별로 나눔(후보 찾기·문맥 고르기·마무리·모델 호출·공통 계산), 동작 같음
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
// [S108] 2027-01-01 flow 분리·Service 경계 트랜잭션에 맞춤
package com.ekl.core.retrieval.blo;

import com.ekl.core.retrieval.DocumentQueryState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.ekl.common.acl.SearchFilter;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.core.ai.GenerationPort;
import com.ekl.core.retrieval.DocumentQuery.Generation;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Prepared;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.InternalLinks;
import com.ekl.core.retrieval.KeywordQuery;
import com.ekl.core.retrieval.OutputGuard;
import com.ekl.core.retrieval.dao.DocumentQueryDao;
import com.ekl.framework.session.SessionCheck;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.util.Hashes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.ekl.core.retrieval.QueryRules.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Phase 4 of a question and the assistant tools: permissions checked again, output checked, request recorded (tx). */
@Component
class QueryFinishImpl implements QueryFinish {
    private final AuthorizationBlo authorization;
    private final DocumentQueryDao dao;
    private final CommandBlo commands;
    private final QueryChecks checks;
    private final QuerySelection selection;
    private final int graphDepth;

    QueryFinishImpl(AuthorizationBlo authorization, DocumentQueryDao dao, CommandBlo commands, QueryChecks checks,
                QuerySelection selection, @Value("${ekl.retrieval.graph-depth:1}") int graphDepth) {
        this.authorization = authorization;
        this.dao = dao;
        this.commands = commands;
        this.checks = checks;
        this.selection = selection;
        this.graphDepth = graphDepth;
    }

    @Override
    public Response finish(Prepared prepared, Generation generated, SessionCheck recheck) {
        var session = prepared.session();
        commands.lockOrganizationForQuery(session.organizationId());
        var sent = prepared.sent();
        Response result;
        if (prepared.early() != null) {
            result = prepared.early();
        } else if (generated == null || generated.answer() == null) {
            result = failed(prepared.id(), generated == null ? "AI_UNAVAILABLE" : generated.failure());
        } else {
            // A permission or policy change committed while the model was writing is caught here, under the lock
            // that permission changes take exclusively.
            var hits = List.copyOf(sent.values());
            result = checks.stillAllowed(recheck, session, hits) ? accept(prepared, generated.answer())
                    : response(prepared.id(), "DENIED", "ACL_CHANGED");
        }
        if (prepared.pipeline() == null) return result;
        var latency = (int) Math.min(Integer.MAX_VALUE,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - prepared.started()));
        var auditReason = prepared.allFiltered() ? "ALL_FILTERED" : result.outcomeReason();
        var recorded = result.status().equals("ANSWERED") || generated != null ? sent : Map.<String, Hit>of();
        dao.record(session, prepared.pipeline(), prepared.issueId(),
                Hashes.sha256(prepared.question().getBytes(UTF_8)), latency, result, auditReason,
                prepared.config(), prepared.retrieved(), new LinkedHashMap<>(recorded), prepared.trace());
        return result;
    }

    /** Output checks on a generated answer; the answer is only returned when every one passes. */
    @Override
    public Response accept(Prepared prepared, GenerationPort.GeneratedAnswer result) {
        var id = prepared.id();
        var sent = prepared.sent();
        var flags = result.flags() == null ? List.<String>of() : result.flags();
        if (flags.contains("NO_EVIDENCE")) {
            return response(id, "NO_EVIDENCE", "NO_EVIDENCE");
        }
        // The AI service already removes links; this second check stays in case it did not.
        if (!MODES.contains(result.mode()) || OutputGuard.blocks(result.answer())) {
            return response(id, "FAILED", "OUTPUT_BLOCKED");
        }
        var keys = result.citationKeys();
        if (keys == null || keys.isEmpty() || !sent.keySet().containsAll(keys)) {
            return response(id, "CITATION_FAILED", "OUTPUT_BLOCKED");
        }
        var sources = keys.stream().distinct().map(key -> sent.get(key).source(key)).toList();
        // [S074] A link to an EKL detail page stays only when the asking user may read its target now (checked under
        // the same query lock as the sources); otherwise only its text stays. The release-gate probe has no reader,
        // so it keeps none.
        var session = prepared.session();
        var answer = InternalLinks.keepReadable(result.answer(), (type, resource) -> session != null
                && checks.readable(session, type, resource)).answer();
        // The answer is still returned when links were removed or a source looked like an injection attempt;
        // the reason is kept for audit and evaluation.
        var reason = flags.contains("INJECTION_SUSPECTED") ? "INJECTION_SUSPECTED"
                : flags.contains("OUTPUT_BLOCKED") ? "OUTPUT_BLOCKED" : null;
        return new Response(id, "ANSWERED", reason, prepared.degraded(), result.mode(), answer, sources);
    }

    /** [S076] The VOC assistant's search tool: the chosen hits once permissions are checked again (tx). */
    @Override
    public List<com.ekl.core.retrieval.DocumentQuery.Found> found(DocumentQueryState state, SessionCheck recheck) {
        if (state.early() != null) return "DENIED".equals(state.early().status()) ? null : List.of();
        commands.lockOrganizationForQuery(state.session().organizationId());
        var hits = state.reranked() != null ? state.reranked() : state.vector() == null
                ? state.retrieved().subList(0, Math.min(state.topK(), state.retrieved().size()))
                : ruleRerank(state.question(), state.retrieved(), state.topK());
        if (!checks.stillAllowed(recheck, state.session(), hits)) return null;
        return hits.stream().map(hit -> new com.ekl.core.retrieval.DocumentQuery.Found(hit.resource(), hit.type(),
                hit.version(), hit.title(), hit.text())).toList();
    }

    @Override
    public List<com.ekl.core.retrieval.DocumentQuery.Found> related(SessionContext session, UUID resource, String title,
                                                             int limit, SessionCheck recheck) {
        commands.lockOrganizationForQuery(session.organizationId());
        var pipeline = dao.pipeline(session.organizationId()).orElse(null);
        var filter = authorization.searchFilter(session);
        if (pipeline == null || graphDepth < 0 || filter.isEmpty()) return List.of();
        var seeds = dao.eligibleRevisions(filter, resource);
        if (seeds.isEmpty()) return List.of();
        var keywords = KeywordQuery.of(title == null ? "" : title);
        var hits = selection.withNeighbors(dao.graphNeighbors(false, filter, pipeline, seeds, keywords, graphDepth, limit));
        if (!checks.stillAllowed(recheck, session, hits)) return null;
        return hits.stream().map(hit -> new com.ekl.core.retrieval.DocumentQuery.Found(hit.resource(), hit.type(),
                hit.version(), hit.title(), contextText(hit, true))).toList();
    }
}
