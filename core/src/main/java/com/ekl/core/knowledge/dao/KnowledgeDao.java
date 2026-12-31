// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: 지식 판 표와 하위 표의 유일한 쓰기 DAO
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.core.knowledge.dao;

import com.ekl.core.issue.KnowledgeReuse;
import com.ekl.core.knowledge.SourcePolicy;
import com.ekl.core.knowledge.LockedVersion;
import com.ekl.core.knowledge.KnowledgeRevisionPublished;
import com.ekl.core.knowledge.NewKnowledge;
import com.ekl.framework.session.SessionContext;
import com.ekl.core.knowledge.KnowledgeVersionSummary;
import com.ekl.framework.dao.TableDao;
import java.util.Optional;
import java.util.UUID;

/**
 * The owner of knowledge versions and of the knowledge, sources, edit history, draft origins and reuse records.
 * Every write to those tables is here; reviews, follow-ups and the workspace only read them.
 */
public interface KnowledgeDao extends TableDao<KnowledgeVersionSummary>, KnowledgeReuse {

    Optional<LockedVersion> lock(UUID organization, UUID id, UUID version);

    void retire(UUID id, UUID version, long revision, String reason);

    void editDraft(UUID version, long revision, UUID actor, String body, byte[] hash);

    /** Policy classification of the version (a source above it would leak through the knowledge). */
    int classification(UUID version);

    boolean hasDocumentSource(UUID version, UUID documentVersion);

    void addRelatedSource(UUID version, UUID documentVersion, UUID document, String locator);

    /** Removes a RELATED document source and gives its document; empty when it is not one. */
    Optional<UUID> removeRelatedSource(UUID version, UUID source);

    void touch(UUID version, long revision);

    void createDraft(SessionContext session, UUID knowledge, UUID version, NewKnowledge input, byte[] contentHash);

    void addSource(UUID version, NewKnowledge.Source source, SourcePolicy policy);

    /** The active published version of the knowledge, locked, with its policy department and classification. */
    Optional<KnowledgeRevisionPublished> lockActivePublished(UUID organization, UUID knowledge, UUID version);

    /** Inserts version max+1 copying kind, body and sources of the published version. */
    void insertRevision(UUID knowledge, UUID published, UUID revision, UUID actor);

    /** The knowledge version was applied when an issue closed (reuse record). */
    void recordReuse(UUID knowledgeVersion, UUID issue, UUID decision, String reason, UUID actor);

    void registerDraftOrigin(UUID id, UUID version);

    /** The draft's origin: AI (from the model's original) or TEMPLATE, with the AI result it came from if any. */
    void registerDraftOrigin(UUID id, UUID version, String draftedBy, UUID analysis);

    /** The next periodic review date of a published version (locked by the caller at {@code expected}). */
    void setReviewDue(UUID version, long expected, java.time.OffsetDateTime next);

    /** The version is under review for its latest submission. */
    void markInReview(UUID version, UUID author);

    /** The version is published; its first periodic review is in 180 days (or when it expires, if sooner). */
    void publish(UUID version);

    /** The version is a draft again (returned, rejected or withdrawn). */
    void returnToDraft(UUID version);

    /** This version and its index revision are searched, unless it is not in effect or a later one already is. */
    void activateIndex(UUID version, UUID revision);

    /** Knowledge whose searched version is this one has no searched version any more. */
    void deactivateIndex(UUID version);

    /** Index revisions this pipeline already built for the current content (and policy) become the searched ones. */
    void adoptPipelineIndex(UUID organization, UUID version);

}
