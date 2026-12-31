// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S015] 2026-11-29 개발용 시연 조직과 샘플 VOC 3건 생성
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
package com.ekl.core.issue.blo;

import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.UUID;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.blob.BlobStore;
import com.ekl.core.issue.TriagedIssue;

import com.ekl.core.issue.IntakeChange;
import com.ekl.common.document.dao.BlobDao;
import com.ekl.core.issue.dao.IssueDao;
import com.ekl.core.issue.dao.IssueIntakeDao;
import com.ekl.framework.util.Hashes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class IssueIntakeBloImpl implements IssueIntakeBlo {
    private final AuthorizationBlo auth;
    private final PolicyRegistrationBlo policies;
    private final CommandBlo commands;
    private final BlobStore blobs;
    private final IssueIntakeDao dao;
    private final IssueCommandBlo issues;
    private final IssueDao issueRows;
    private final BlobDao blobRecords;

    IssueIntakeBloImpl(AuthorizationBlo auth, PolicyRegistrationBlo policies,
                        CommandBlo commands, BlobStore blobs, IssueIntakeDao dao, IssueCommandBlo issues,
                        IssueDao issueRows, BlobDao blobRecords) {
        this.issueRows = issueRows;
        this.blobRecords = blobRecords;
        this.auth = auth;
        this.policies = policies;
        this.commands = commands;
        this.blobs = blobs;
        this.dao = dao;
        this.issues = issues;
    }

    @Override
    public CommandResult intake(SessionContext session, String key, IntakeChange.Intake input) {
        var channel = input.channel() == null ? "MANUAL" : input.channel();
        if (!("MANUAL".equals(channel) || "INTERNAL_MANUAL".equals(channel))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var department = authorizeIntake(session, input.departmentId(), "VOICE_INTAKE_CREATE");
        return intake(session, key, input, channel, department, false);
    }

    @Override
    public CommandResult intakeSynthetic(SessionContext session, String key, IntakeChange.Intake input) {
        var department = authorizeIntake(session, input.departmentId(), "VOICE_INTAKE_CREATE");
        return intake(session, key, input, "INTERNAL_MANUAL", department, true);
    }

    @Override
    public IntakeChange.ImportResult importCsv(SessionContext session, String key, UUID department, String csv) {
        var owner = authorizeIntake(session, department, "VOICE_INTAKE_IMPORT");
        var rows = IssueCsv.parse(csv, owner);
        var result = commands.once(session, "POST /issues/import", key, CommandRules.digest(owner, csv), 202, () -> {
            long accepted = 0;
            for (var row : rows) {
                if (intake(session, null, row, "CSV", owner, false) != null) accepted++;
            }
            return new CommandResult(null, null, accepted);
        });
        var accepted = Math.toIntExact(result.rowVersion());
        return new IntakeChange.ImportResult(accepted, rows.size() - accepted);
    }

    private CommandResult intake(SessionContext session, String key, IntakeChange.Intake input, String channel, UUID department,
                                 boolean synthetic) {
        var title = CommandRules.required(input.title(), 255);
        CommandRules.required(input.body(), 100_000);
        if (input.receivedAt() == null || input.body().indexOf(0) >= 0 || title.indexOf(0) >= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var product = CommandRules.required(input.productCode(), 120);
        var urgency = input.urgency() == null ? null : CommandRules.required(input.urgency(), 60);
        var originalExternalId = input.externalId() == null ? null : CommandRules.required(input.externalId(), 255);
        var externalId = originalExternalId == null ? null : session.organizationId() + "/" + originalExternalId;
        if (input.customerId() != null && !dao.validCustomer(session.organizationId(), input.customerId())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var raw = input.body().getBytes(StandardCharsets.UTF_8);
        var date = input.receivedAt().withOffsetSameInstant(ZoneOffset.UTC).toLocalDate();
        var fingerprint = CommandRules.digest(department, channel, date, input.body().strip());
        var requestHash = CommandRules.digest(fingerprint, title, input.customerId(), product, input.receivedAt().toInstant(),
                urgency, externalId, raw);
        java.util.function.Supplier<CommandResult> register = () -> {
            if (dao.duplicate(session.organizationId(), fingerprint, channel, externalId).isPresent()) {
                if ("CSV".equals(channel)) return null;
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            var id = UUID.randomUUID();
            policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), id, "ISSUE",
                    department, 3, null));
            var normalized = new IntakeChange.Intake(title, input.body(), department, input.customerId(), product,
                    input.receivedAt(), channel, urgency, originalExternalId);
            var dataset = dao.dataset(session.organizationId(), channel, synthetic);
            var blob = blobs.store(raw);
            blobRecords.add(blob, Hashes.sha256(raw), raw.length, "text/plain; charset=utf-8", "RAW_SENSITIVE",
                    session.accountId());
            issueRows.createVoice(session, id, department, channel, externalId, fingerprint, normalized, blob, dataset);
            dao.provenance(dataset, id, normalized.externalId());
            var job = commands.enqueue("ISSUE", id, 0, "VoiceIntakeRequested", session.accountId(), null);
            return new CommandResult(id, job, 0L);
        };
        return "CSV".equals(channel) ? register.get()
                : commands.once(session, "POST /issues/intake", key, requestHash, 202, register);
    }

    private UUID authorizeIntake(SessionContext session, UUID requested, String role) {
        if (!auth.hasRole(session, role, null)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        commands.lockWork(session.organizationId());
        var department = requested == null ? dao.primaryDepartment(session)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT)) : requested;
        if (!auth.hasRole(session, role, department)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return department;
    }

    @Override
    public CommandResult triage(SessionContext session, UUID id, String key, IntakeChange.Triage input) {
        if (!auth.hasRole(session, "VOICE_TRIAGE", null)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (input.department() == null || input.handler() == null
                || (input.relatedDepartments() != null && !input.relatedDepartments().isEmpty())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        var type = CommandRules.required(input.type(), 120);
        var urgency = CommandRules.required(input.urgency(), 60);
        var reason = input.overrideReason() == null ? null : CommandRules.required(input.overrideReason(), 2000);
        commands.lockOrganization(session.organizationId());
        var issue = issueRows.lockVoice(session.organizationId(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var access = auth.checkRead(session, id, "ISSUE");
        if (!access.allowed() || access.emergency()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var hash = CommandRules.digest(type, urgency, input.department(), input.handler(), reason, input.expectedVersion());
        return commands.once(session, "POST /issues/" + id + "/triage", key, hash, 200, () -> {
            CommandRules.requireVersion(issue.version(), input.expectedVersion());
            if (!"ANALYZED".equals(issue.status()) && !"ANALYSIS_FAILED".equals(issue.status())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            if (reason == null && (changed(issue.proposedType(), type) || changed(issue.proposedUrgency(), urgency)
                    || changed(issue.proposedDepartment(), input.department().toString()))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            var version = issues.confirmTriage(session, new TriagedIssue(id, input.department(), input.handler(),
                    issue.received(), issue.classification(), type, urgency, reason, issue.version()), issue.status());
            return new CommandResult(id, null, version);
        });
    }

    private boolean changed(String proposal, String confirmed) {
        return proposal != null && !proposal.equals(confirmed);
    }
}
