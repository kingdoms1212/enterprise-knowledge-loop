package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;

public interface KnowledgeRevisionDao {
    /** The active published version of the knowledge, locked, with its policy department and classification. */
    Optional<Published> lockActivePublished(UUID organization, UUID knowledge, UUID version);

    /** The open (DRAFT or REVIEW) version of the knowledge, if one exists. */
    Optional<UUID> openVersion(UUID knowledge);

    /** Inserts version max+1 copying kind, body and sources of the published version. */
    void insertRevision(UUID knowledge, UUID published, UUID revision, UUID actor);

    void audit(UUID organization, UUID actor, UUID published, UUID revision);

    record Published(UUID id, UUID knowledgeId, UUID department, int classification) {
    }
}
