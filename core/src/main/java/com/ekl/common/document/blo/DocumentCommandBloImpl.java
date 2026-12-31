// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S009] 2026-11-29 검색 게이트 잠금 범위 축소와 대기 상한
// [S010] 2026-11-29 문서 게시·회수 권한을 선택 발령 기준으로 판정
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
// [S099] 2027-01-01 HTTP 예외(ResponseStatusException) 대신 framework 업무 예외를 던짐, HTTP 변환은 웹 층 GlobalExceptionHandler 한 곳
// [S101] 2027-01-01 명령 순서(조직 잠금 → 행 잠금·조회 → 권한 확인 → 버전 비교)를 CommandBlo.locked 한 곳으로
package com.ekl.common.document.blo;

import com.ekl.common.document.LockedDocument;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.nio.file.Files;
import java.util.zip.ZipFile;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.acl.blo.AuthorizationBlo;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import com.ekl.framework.exception.ConflictException;
import com.ekl.framework.exception.ForbiddenException;
import com.ekl.framework.exception.NotFoundException;
import com.ekl.framework.exception.UnprocessableException;
import com.ekl.framework.session.SessionContext;
import com.ekl.common.document.DocumentChange;
import com.ekl.common.document.dao.BlobDao;
import com.ekl.common.document.dao.DocumentDao;
import com.ekl.framework.blo.CommandResult;
import com.ekl.framework.blo.CommandRules;
import com.ekl.common.support.blo.CommandBlo;
import com.ekl.common.support.blob.BlobStore;
import com.ekl.framework.util.Hashes;
import com.ekl.common.support.CommandLock;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

@Component
class DocumentCommandBloImpl implements DocumentCommandBlo {
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private final AuthorizationBlo auth;
    private final PolicyRegistrationBlo policies;
    private final CommandBlo commands;
    private final BlobStore blobs;
    private final DocumentDao dao;
    private final BlobDao blobRecords;

    DocumentCommandBloImpl(AuthorizationBlo auth, PolicyRegistrationBlo policies,
                           CommandBlo commands, BlobStore blobs, DocumentDao dao, BlobDao blobRecords) {
        this.auth = auth;
        this.policies = policies;
        this.commands = commands;
        this.blobs = blobs;
        this.dao = dao;
        this.blobRecords = blobRecords;
    }

    @Override
    public RegistrationPolicyPreview preview(SessionContext session, DocumentChange.PolicyPreview input) {
        requireUploadTarget(session, input.department(), input.classification());
        if (input.folder() != null) {
            var read = auth.checkRead(session, input.folder(), "FOLDER");
            if (!read.allowed() || read.emergency()) {
                throw new NotFoundException();
            }
            requireFolderWrite(session, input.folder());
        }
        return policies.preview(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), null,
                "DOCUMENT", input.department(), input.classification(), input.folder()));
    }

    @Override
    public CommandResult create(SessionContext session, String key, DocumentChange.Create input) {
        var title = CommandRules.required(input.title(), 255);
        requireUploadTarget(session, input.department(), input.classification());
        commands.lockWork(session.organizationId());
        requireFolderWrite(session, input.folder());
        var file = validatedFile(input.file());
        return commands.once(session, "POST /documents", key,
                CommandRules.digest(title, input.department(), input.folder(), input.classification(), file.mime(), file.hash()),
                202, () -> {
                    var id = UUID.randomUUID();
                    policies.register(new ResourcePolicyRegistration(session.organizationId(), session.accountId(), id,
                            "DOCUMENT", input.department(), input.classification(), input.folder()));
                    dao.create(id, input.department(), input.folder(), title);
                    return append(session, id, 0, file);
                });
    }

    @Override
    public CommandResult addVersion(SessionContext session, UUID id, String key, Long version, DocumentChange.File file) {
        commands.lockWork(session.organizationId());
        var document = locked(session, id, "WRITE");
        requireUpload(session, document.department());
        var content = validatedFile(file);
        return commands.once(session, "POST /documents/" + id + "/versions", key,
                CommandRules.digest(version, content.mime(), content.hash()), 202, () -> {
                    CommandRules.requireVersion(document.revision(), version);
                    return append(session, id, document.revision(), content);
                });
    }

    @Override
    public CommandResult publish(SessionContext session, UUID id, UUID revision, String key, Long version) {
        commands.lockOrganization(session.organizationId());
        var document = locked(session, id, "READ");
        requirePublisher(session, document, id);
        return commands.once(session, "POST /documents/" + id + "/versions/" + revision + "/publish", key,
                CommandRules.digest(version), 202, () -> {
                    CommandRules.requireVersion(document.revision(), version);
                    if (!dao.publishable(id, revision)) {
                        throw new ConflictException();
                    }
                    dao.publish(id, revision, session.accountId(), document.revision());
                    commands.bumpPolicyEpoch(session.organizationId());
                    var job = commands.enqueue("DOCUMENT", id, document.revision() + 1, "IndexRequested",
                            session.accountId(), revision);
                    return new CommandResult(id, job, document.revision() + 1);
                });
    }

    @Override
    public CommandResult unpublish(SessionContext session, UUID id, UUID version, Long expectedVersion) {
        var document = commands.locked(session, CommandLock.ORGANIZATION, () -> lockRow(session, id), found -> {
            requireAction(session, id, "READ");
            requirePublisher(session, found, id);
        }, LockedDocument::revision, expectedVersion);
        if (!dao.unpublish(id, version, document.revision())) {
            throw new ConflictException();
        }
        var next = document.revision() + 1;
        commands.bumpPolicyEpoch(session.organizationId());
        var job = commands.enqueue("DOCUMENT", id, next, "IndexRetire", session.accountId(), version);
        return new CommandResult(id, job, next);
    }

    @Override
    public CommandResult retire(SessionContext session, UUID id, DocumentChange.Retire input) {
        var document = commands.locked(session, CommandLock.ORGANIZATION, () -> lockRow(session, id), found -> {
            requireAction(session, id, "DOCUMENT_MANAGE");
            if (!auth.hasRole(session, "DOCUMENT_MANAGE", found.department())) {
                throw new ForbiddenException();
            }
        }, LockedDocument::revision, input.expectedVersion());
        dao.retire(id, session.accountId(), CommandRules.required(input.reason(), 2000), document.revision());
        commands.bumpPolicyEpoch(session.organizationId());
        var job = commands.enqueue("DOCUMENT", id, document.revision() + 1, "IndexRetire", session.accountId(), null);
        return new CommandResult(id, job, document.revision() + 1);
    }

    private LockedDocument locked(SessionContext session, UUID id, String action) {
        var document = lockRow(session, id);
        requireAction(session, id, action);
        return document;
    }

    private LockedDocument lockRow(SessionContext session, UUID id) {
        return dao.lock(session.organizationId(), id).orElseThrow(NotFoundException::new);
    }

    /** 404 when the session may not take the action on the document (or only under emergency access). */
    private void requireAction(SessionContext session, UUID id, String action) {
        var decision = auth.check(session, id, "DOCUMENT", action);
        if (!decision.allowed() || decision.emergency()) {
            throw new NotFoundException();
        }
    }

    private void requireUpload(SessionContext session, UUID department) {
        if (!auth.hasRole(session, "DOCUMENT_UPLOAD", department)) {
            throw new ForbiddenException();
        }
    }

    private void requireUploadTarget(SessionContext session, UUID department, Integer classification) {
        if (department == null || classification == null || classification < 0 || classification > 3) {
            throw new UnprocessableException();
        }
        requireUpload(session, department);
    }

    private void requireFolderWrite(SessionContext session, UUID folder) {
        if (folder != null && !auth.check(session, folder, "FOLDER", "WRITE").allowed()) {
            throw new NotFoundException();
        }
    }

    /**
     * Publishing changes search eligibility, so it is judged with the selected assignment only: the uploader needs
     * the owner department's upload role and WRITE, a manager needs the owner department's manage role and
     * DOCUMENT_MANAGE. Owning the account that uploaded the document is not enough on its own.
     */
    private void requirePublisher(SessionContext session, LockedDocument document, UUID id) {
        boolean uploader = session.accountId().equals(document.owner())
                && auth.hasRole(session, "DOCUMENT_UPLOAD", document.department())
                && auth.check(session, id, "DOCUMENT", "WRITE").allowed();
        boolean manager = auth.hasRole(session, "DOCUMENT_MANAGE", document.department())
                && auth.check(session, id, "DOCUMENT", "DOCUMENT_MANAGE").allowed();
        if (!uploader && !manager) {
            throw new ForbiddenException();
        }
    }

    private CommandResult append(SessionContext session, UUID id, long revision, ValidatedFile file) {
        var version = UUID.randomUUID();
        var blob = blobs.store(file.content());
        try {
            blobRecords.add(blob, file.hash(), file.content().length, file.mime(), "QUARANTINE", session.accountId());
            dao.addVersion(id, version, blob, file.hash(), file.mime(), session.accountId());
        } catch (DuplicateKeyException exception) {
            throw new ConflictException();
        }
        dao.replaceCurrent(id, version, revision);
        var job = commands.enqueue("DOCUMENT", id, revision + 1, "ParseRequested", session.accountId(), version);
        return new CommandResult(id, job, revision + 1);
    }

    private ValidatedFile validatedFile(DocumentChange.File file) {
        var name = file.name() == null ? "" : file.name().toLowerCase(Locale.ROOT);
        var bytes = file.bytes();
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new UnprocessableException();
        }
        var mime = "";
        try {
            if (name.endsWith(".pdf") && bytes.length >= 5
                    && new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
                mime = "application/pdf";
            } else if (name.endsWith(".txt")) {
                if (StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().indexOf(0) < 0) {
                    mime = "text/plain";
                }
            } else if (name.endsWith(".docx") && isWordDocument(bytes)) {
                mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            }
        } catch (IOException exception) {
            throw new UnprocessableException();
        }
        if (mime.isEmpty()) {
            throw new UnprocessableException();
        }
        return new ValidatedFile(bytes, mime, Hashes.sha256(bytes));
    }

    private boolean isWordDocument(byte[] bytes) throws IOException {
        var temporaryFile = Files.createTempFile("ekl-upload-", ".zip");
        try {
            Files.write(temporaryFile, bytes);
            try (var zip = new ZipFile(temporaryFile.toFile())) {
                return zip.getEntry("[Content_Types].xml") != null && zip.getEntry("word/document.xml") != null;
            }
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }

    private record ValidatedFile(byte[] content, String mime, byte[] hash) {
    }
}
