package com.ekl.core.voice.blo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.support.CursorPage;
import com.ekl.common.support.service.LocalBlobStore;
import com.ekl.core.voice.VoiceWorkspace;
import com.ekl.common.acl.service.AuthorizationService;
import com.ekl.common.auth.SessionContext;
import com.ekl.common.support.AuthorizedPage;
import com.ekl.core.audit.ResourceAccessAudit;
import com.ekl.core.audit.service.AuditService;
import com.ekl.core.voice.dao.VoiceWorkspaceDao;
import org.springframework.stereotype.Component;

@Component
class VoiceWorkspaceBloImpl implements VoiceWorkspaceBlo {
    private final VoiceWorkspaceDao dao;
    private final AuthorizationService authorization;
    private final AuditService audit;
    private final LocalBlobStore blobs;

    VoiceWorkspaceBloImpl(VoiceWorkspaceDao dao, AuthorizationService authorization, AuditService audit, LocalBlobStore blobs) {
        this.dao = dao;
        this.authorization = authorization;
        this.audit = audit;
        this.blobs = blobs;
    }

    @Override
    public CursorPage<VoiceWorkspace.Row> list(SessionContext session, String cursor, int limit) {
        return AuthorizedPage.read(session, "VOICE", cursor, limit, authorization,
                (after, batch) -> dao.candidates(session.organizationId(), after, batch), dao::findRow);
    }

    @Override
    public Optional<VoiceWorkspace.Detail> find(SessionContext session, UUID id) {
        var access = authorization.checkRead(session, id, "VOICE");
        var scope = access.scope();
        var detail = access.allowed() && !access.emergency()
                ? dao.findDetail(scope, authorization.hasRole(session, "VOICE_TRIAGE", null),
                        authorization.check(session, id, "VOICE", "READ_RAW").allowed())
                : Optional.<VoiceWorkspace.Detail>empty();
        var reason = access.emergency() ? "EMERGENCY_CONTEXT_REQUIRED" : access.reasonCode();
        audit.recordAccess(new ResourceAccessAudit(session, access.personId(), id, "VOICE", "READ",
                detail.isPresent(), reason, scope == null ? null : scope.policyRevision()));
        return detail;
    }

    @Override
    public Optional<VoiceWorkspace.Raw> raw(SessionContext session, UUID id) {
        var clean = authorization.checkRead(session, id, "VOICE");
        var access = authorization.check(session, id, "VOICE", "READ_RAW");
        var scope = access.scope();
        Optional<VoiceWorkspace.Raw> payload = Optional.empty();
        String reason = access.reasonCode();
        if (clean.allowed() && !clean.emergency() && access.allowed() && !access.emergency()) {
            payload = dao.rawInput(scope).flatMap(this::readOriginal);
            if (payload.isEmpty()) reason = "VOICE_RAW_UNAVAILABLE";
        } else if (!clean.allowed() || clean.emergency()) {
            reason = "VOICE_READ_REQUIRED";
        }
        audit.recordAccess(new ResourceAccessAudit(session, access.personId(), id, "VOICE", "READ_RAW",
                payload.isPresent(), reason, scope == null ? null : scope.policyRevision()));
        return payload;
    }

    private Optional<VoiceWorkspace.Raw> readOriginal(VoiceWorkspaceDao.RawInput input) {
        try {
            var bytes = blobs.read(input.blob(), 400_000);
            if (!MessageDigest.isEqual(input.checksum(), LocalBlobStore.sha256(bytes))) return Optional.empty();
            var original = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            return Optional.of(new VoiceWorkspace.Raw(input.title(), original));
        } catch (IOException | IllegalArgumentException failure) {
            return Optional.empty();
        }
    }

    @Override
    public VoiceWorkspace.Capabilities capabilities(SessionContext session) {
        return new VoiceWorkspace.Capabilities(authorization.hasRole(session, "VOICE_INTAKE_CREATE", null),
                authorization.hasRole(session, "VOICE_INTAKE_IMPORT", null));
    }
}
