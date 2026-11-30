package com.ekl.core.knowledge.blo;

import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.knowledge.NewKnowledge;

public interface KnowledgeRevisionBlo {
    /**
     * Opens a revision draft of the active published version. The caller holds the organization work lock. Returns
     * the existing open version when the knowledge already has one (idempotent).
     */
    NewKnowledge.Created revise(SessionContext session, UUID knowledge, UUID version);

    /** True when the reader may open a revision of the version (WRITE on it and CREATE in its department). */
    boolean mayRevise(SessionContext session, UUID version, UUID department);
}
