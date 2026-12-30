// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.demo;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.ekl.framework.session.RequestActor;
import com.ekl.framework.blo.CommandRules;
import com.ekl.core.issue.IntakeChange;
import com.ekl.core.issue.service.IssueIntakeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * "[샘플 VOC 3건 생성]" for the development demo (design 8.5.1). The VOCs go through the normal intake service into the
 * SYNTHETIC dataset, so cleaning, AI suggestions and permissions behave exactly as for real input.
 */
@RestController
@ConditionalOnProperty(name = "ekl.demo.enabled", havingValue = "true")
class DemoSampleController {
    private static final List<Sample> SAMPLES = List.of(
            new Sample("A", "비밀번호 초기화 메일이 오지 않습니다",
                    "비밀번호 초기화 메일이 오지 않습니다. 스팸함에도 없습니다.", "ACCOUNT"),
            new Sample("B", "PDF 다운로드 시 표가 깨져 보입니다",
                    "PDF 다운로드 시 표가 깨져 보입니다. 화면에서는 정상입니다.", "DOCUMENT_VIEWER"),
            new Sample("C", "업데이트 이후 문서 검색이 느립니다",
                    "업데이트 이후 문서 검색이 8초 이상 걸립니다. 오전 9시 전후로 특히 느립니다.", "SEARCH"));
    private final IssueIntakeService issues;

    DemoSampleController(IssueIntakeService issues) {
        this.issues = issues;
    }

    @PostMapping("/api/v1/demo/sample-issues")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> create(HttpServletRequest request, Authentication auth,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var actor = RequestActor.from(request, auth);
        var batch = CommandRules.required(key, 200);
        // One set per day: a retry with the same key replays, a second set the same day is a duplicate (409).
        var today = OffsetDateTime.now(java.time.ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.DAYS);
        var created = new ArrayList<UUID>();
        for (var sample : SAMPLES) {
            var result = issues.intakeSynthetic(actor, batch + "/" + sample.code(), new IntakeChange.Intake(
                    sample.title(), sample.body(), null, null, sample.product(), today, "INTERNAL_MANUAL",
                    null, "demo-" + sample.code() + "-" + today.toLocalDate()));
            created.add(result.id());
        }
        return Map.of("issue_ids", created);
    }

    private record Sample(String code, String title, String body, String product) {
    }
}
