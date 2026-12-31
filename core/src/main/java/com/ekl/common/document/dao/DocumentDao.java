// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao): 권한 조건은 판정 결과(ReadScope)가 붙임
// [S091] 2026-12-30 표 소유: DocumentCommandDao를 합쳐 문서 표의 유일한 쓰기 DAO로
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.common.document.dao;

import com.ekl.common.acl.DocumentPlacement;
import com.ekl.common.document.LockedDocument;
import java.util.List;
import java.util.Optional;

import com.ekl.common.document.DocumentRow;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.framework.dao.ReadScope;
import com.ekl.framework.dao.TableDao;
import java.util.UUID;

public interface DocumentDao extends TableDao<DocumentRow>, DocumentPlacement {
    /** The document with its current version, under the decision. */
    Optional<DocumentSummary> findSummary(ReadScope scope);

    List<DocumentVersionSummary> findVersions(ReadScope scope);

    Optional<LockedDocument> lock(UUID organization, UUID id);

    void create(UUID id, UUID department, UUID folder, String title);

    /** The next version of the document; its file is recorded first by {@link BlobDao}. */
    void addVersion(UUID id, UUID version, String blob, byte[] hash, String mime, UUID actor);

    void replaceCurrent(UUID id, UUID version, long revision);

    boolean publishable(UUID id, UUID version);

    void publish(UUID id, UUID version, UUID actor, long revision);

    boolean unpublish(UUID id, UUID version, long revision);

    void retire(UUID id, UUID actor, String reason, long revision);

    boolean resetFailedParse(UUID document, UUID version);

    /** The document moves into another folder (policy change). */
    void move(UUID id, UUID folder);

    /** Documents of the resolved succession items now belong to the successor. */
    void transferBySuccession(UUID event, UUID successor);

    /** Locks the document row and gives its owner department (category decision). */
    Optional<UUID> lockDepartment(UUID organization, UUID document);

    /** The confirmed category, when it still is {@code expected}. */
    boolean decideCategory(UUID document, String category, String expected, String overrideReason, UUID actor);

    /** The parse result of a pending version of a document in force (parse worker). */
    void recordParse(UUID document, UUID version, String status, String result);

    /** The published version's new index revision is the one searched. */
    void activateIndex(UUID document, UUID version, UUID revision);

    /** Index revisions this pipeline already built for the current content (and policy) become the searched ones. */
    void adoptPipelineIndex(UUID organization, UUID version);

}
