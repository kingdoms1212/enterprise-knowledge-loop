package com.ekl.common.auth;

import java.util.Map;

import com.ekl.common.auth.filter.SessionContextFilter;
import com.ekl.common.auth.service.LoginService;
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
    SecurityFilterChain webSecurity(HttpSecurity http, SecurityContextRepository securityContexts, LoginService login)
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
                                "/api/v1/department-tasks/{id}/records").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/knowledge/drafts",
                                "/api/v1/knowledge/reviews", "/api/v1/knowledge/versions/{version}", "/api/v1/knowledge/{id}/versions/{version}/approval-line",
                                "/api/v1/distributions/inbox", "/api/v1/distributions/departments", "/api/v1/knowledge-candidates", "/api/v1/knowledge/review-due", "/api/v1/emergency-access-requests", "/api/v1/admin/no-reader-items", "/api/v1/operations", "/api/v1/operations/capabilities",
                                "/api/v1/jobs/{id}", "/api/v1/policy-change-requests", "/api/v1/pipelines",
                                "/api/v1/org-change-events", "/api/v1/org-change-events/{id}/manual-items",
                                "/api/v1/documents/{id}/policy-rules", "/api/v1/document-folders/{id}/policy-rules").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/documents", "/api/v1/documents/policy-preview", "/api/v1/demo/sample-issues",
                                "/api/v1/rag/queries", "/api/v1/feedback",
                                "/api/v1/documents/{id}/versions",
                                "/api/v1/documents/{id}/versions/{version}/publish",
                                "/api/v1/documents/{id}/versions/{version}/unpublish", "/api/v1/documents/{id}/retire",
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
                                "/api/v1/pipelines/{id}/rollback", "/api/v1/org-change-events",
                                "/api/v1/org-change-events/{id}/{command}").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/document-folders/{id}",
                                "/api/v1/knowledge/{id}/versions/{version}").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/document-folders/{id}").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/v1/sessions/current/assignment", "/api/v1/issues/{id}/knowledge-setting").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/sessions/current").authenticated()
                        .anyRequest().denyAll())
                .addFilterAfter(new SessionContextFilter(login), AuthorizationFilter.class)
                .build();
    }
}
