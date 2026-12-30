// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
// [S011] 2026-11-29 종결 전 AI 지식화 설정과 종결 후 자동 초안
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S018] 2026-11-29 지식 상신 회수
// [S020] 2026-11-29 지식화 후보 감지와 지식 재검토 기한
// [S021] 2026-11-29 긴급 열람과 볼 수 있는 사람이 없는 자료 관리
// [S022] 2026-11-29 배포 대상 미리보기
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S027] 2026-11-29 유사 이슈 후보와 AI 결과 피드백 API
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S035] 2026-11-30 결재선 합의 부서 수기 조정
// [S036] 2026-11-30 지식 초안 공식 근거 추가·제거
// [S051] 2026-12-09 검색 검증(추적) 화면
// [S076] 2026-12-28 VOC 처리 도우미 경로
// [S082] 2026-12-30 문서 성격 확정 경로
package com.ekl.common.auth;

import java.util.Map;

import com.ekl.framework.session.SessionContextFilter;
import com.ekl.framework.session.CurrentSession;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
class CoreSecurity {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder()));
    }

    @Bean
    SecurityContextRepository securityContexts() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain webSecurity(HttpSecurity http, SecurityContextRepository securityContexts, CurrentSession sessions)
            throws Exception {
        return http.securityContext(context -> context.securityContextRepository(securityContexts))
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, failure) -> SessionContextFilter.unauthorized(response))
                        .accessDeniedHandler((request, response, failure) -> SessionContextFilter.forbidden(
                                response, failure instanceof CsrfException ? "CSRF_REQUIRED" : "FORBIDDEN")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(EndpointRequest.to("health")).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/authentication/csrf",
                                "/api/v1/authentication/providers").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/sessions").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/me", "/api/v1/me/assignments").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/documents", "/api/v1/documents/{id}",
                                "/api/v1/document-folders", "/api/v1/document-library/capabilities").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/issues", "/api/v1/issues/capabilities",
                                "/api/v1/issues/{id}", "/api/v1/issues/{id}/raw", "/api/v1/issues/{id}/similar",
                                "/api/v1/issues/{id}/handler", "/api/v1/issues/{id}/department-tasks", "/api/v1/department-tasks",
                                "/api/v1/department-tasks/{id}/records",
                                // [S076] 2026-12-28 VOC 처리 도우미 실행 기록
                                "/api/v1/issues/{id}/assistant-runs").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/knowledge/drafts",
                                "/api/v1/knowledge/reviews", "/api/v1/knowledge/versions/{version}", "/api/v1/knowledge/{id}/versions/{version}/approval-line",
                                "/api/v1/distributions/inbox", "/api/v1/distributions/departments", "/api/v1/knowledge-candidates", "/api/v1/knowledge/review-due", "/api/v1/emergency-access-requests", "/api/v1/admin/no-reader-items", "/api/v1/operations", "/api/v1/operations/capabilities",
                                "/api/v1/jobs/{id}", "/api/v1/policy-change-requests", "/api/v1/pipelines", "/api/v1/rag-requests", "/api/v1/rag-requests/{id}",
                                "/api/v1/org-change-events", "/api/v1/org-change-events/{id}/manual-items",
                                "/api/v1/documents/{id}/policy-rules", "/api/v1/document-folders/{id}/policy-rules").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/documents", "/api/v1/documents/policy-preview", "/api/v1/demo/sample-issues",
                                "/api/v1/rag/queries", "/api/v1/feedback",
                                "/api/v1/documents/{id}/versions",
                                "/api/v1/documents/{id}/versions/{version}/publish",
                                "/api/v1/documents/{id}/versions/{version}/unpublish", "/api/v1/documents/{id}/retire",
                                "/api/v1/documents/{id}/category",
                                "/api/v1/document-folders", "/api/v1/issues/intake", "/api/v1/issues/import", "/api/v1/issues/{id}/triage",
                                "/api/v1/issues/{id}/close", "/api/v1/issues/{id}/knowledge-drafts", "/api/v1/issues/{id}/decisions", "/api/v1/issues/{id}/links", "/api/v1/issues/{id}/links/{link}/remove", "/api/v1/issues/{id}/duplicate",
                                "/api/v1/issues/{id}/handler", "/api/v1/issues/{id}/department-tasks", "/api/v1/department-tasks/{id}/{command}",
                                "/api/v1/knowledge", "/api/v1/knowledge/{id}/versions/{version}/retire",
                                "/api/v1/knowledge/{id}/versions/{version}/submit", "/api/v1/knowledge/{id}/versions/{version}/review-complete", "/api/v1/knowledge/{id}/versions/{version}/sources", "/api/v1/knowledge/{id}/versions/{version}/sources/{source}/remove", "/api/v1/knowledge/{id}/versions/{version}/revise",
                                "/api/v1/knowledge-candidates/{id}/promote", "/api/v1/knowledge-candidates/{id}/dismiss",
                                "/api/v1/emergency-access-requests", "/api/v1/emergency-access-requests/{id}/{command}", "/api/v1/admin/no-reader-items/{id}/resolve", "/api/v1/knowledge/{id}/versions/{version}/withdraw", "/api/v1/approval-steps/{step}/decision",
                                "/api/v1/distributions", "/api/v1/distributions/preview", "/api/v1/distributions/{id}/acknowledgements",
                                "/api/v1/distributions/{id}/redeliver", "/api/v1/jobs/{id}/retry",
                                "/api/v1/documents/{id}/move", "/api/v1/document-folders/{id}/move",
                                "/api/v1/documents/{id}/policy-rules/preview", "/api/v1/document-folders/{id}/policy-rules/preview",
                                "/api/v1/documents/{id}/policy-rules/changes", "/api/v1/document-folders/{id}/policy-rules/changes",
                                "/api/v1/policy-change-requests/{id}/decision", "/api/v1/pipelines/{id}/activate",
                                "/api/v1/pipelines/{id}/candidate-index", "/api/v1/pipelines/{id}/eval-runs", "/api/v1/eval-sets",
                                "/api/v1/feedback/{id}/eval-items",
                                "/api/v1/pipelines/{id}/rollback", "/api/v1/org-change-events",
                                // [S071] 2026-12-28 분류 프롬프트 활성화·롤백
                                "/api/v1/triage-prompts/{id}/activate", "/api/v1/triage-prompts/{id}/rollback",
                                // [S075] 2026-12-28 분류 방식을 키워드 규칙으로 되돌리기
                                "/api/v1/triage-rules/activate",
                                // [S076] 2026-12-28 VOC 처리 도우미 실행·제안 승인·거절
                                "/api/v1/issues/{id}/assistant-runs", "/api/v1/assistant-proposals/{id}/approve",
                                "/api/v1/assistant-proposals/{id}/reject",
                                "/api/v1/org-change-events/{id}/{command}").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/document-folders/{id}",
                                "/api/v1/knowledge/{id}/versions/{version}").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/document-folders/{id}").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/sessions/current/assignment", "/api/v1/issues/{id}/knowledge-setting",
                                // [S072] 2026-12-28 부서가 하는 일(분류 제안 후보 설명)
                                "/api/v1/triage-departments/{id}/duty").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/sessions/current").authenticated()
                        .anyRequest().denyAll())
                .addFilterAfter(new SessionContextFilter(sessions), AuthorizationFilter.class)
                .build();
    }
}
