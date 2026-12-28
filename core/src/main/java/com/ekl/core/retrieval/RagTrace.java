// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S051] 2026-12-09 검색 검증(추적) 화면
package com.ekl.core.retrieval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Search trace screen: one question explained stage by stage. No question text is stored or returned. */
public final class RagTrace {
    private RagTrace() {}

    public record Summary(UUID id, OffsetDateTime createdAt, String requester, String status, String reason,
                          String config, Integer latencyMs, int retrieved, int reranked, int context, int cited) {}

    /**
     * readable: the viewer can read the source resource now. Otherwise title and snippet are null and only the
     * position, scores and a short hash of the chunk id are shown.
     */
    public record Source(String stage, int rank, Float score, Integer keywordRank, Integer vectorRank,
                         String citationKey, String chunkRef, String resourceType, boolean readable, String title,
                         Integer versionNumber, String snippet, Integer graphHops, Path path) {}

    /**
     * [S077] Evidence path of a graph candidate as the viewer may see it: the search hit it started from, the concept
     * that hit names, the relations followed and the concept this candidate names. Names are shown only when the
     * viewer can read the seed, the candidate and every resource a relation came from; otherwise complete is false
     * and only the number of relations is left.
     */
    public record Path(boolean complete, String seedTitle, String via, List<String> relations, String reached,
                       int hops) {}

    /** [S077] A stored path with what is needed to check it for a viewer. */
    public record StoredPath(int rank, UUID seedResource, String seedType, String seedTitle, String via,
                             List<StoredRelation> relations, UUID resource, String resourceType, String reached) {}

    public record StoredRelation(String type, UUID resource, String resourceType) {}

    public record Detail(Summary summary, String pipeline, long policyEpoch, Integer filterAclCount,
                         Map<String, Integer> stageMs, String generationMode, List<String> flags,
                         Integer inputTokens, Integer outputTokens, List<Source> sources) {}

    /** A row as stored, before the viewer's current read permission is applied. */
    public record StoredSource(String stage, int rank, Float score, Integer keywordRank, Integer vectorRank,
                               String citationKey, UUID chunk, UUID resource, String resourceType, String title,
                               Integer versionNumber, String text, Integer graphHops) {}
}
