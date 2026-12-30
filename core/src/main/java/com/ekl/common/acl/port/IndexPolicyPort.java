// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 정책 변경이 검색 색인의 정책 사본을 맞추는 통로(색인 표의 소유 DAO가 구현)
package com.ekl.common.acl.port;

import java.util.List;
import java.util.UUID;

/**
 * The search index keeps a copy of each document's policy (revision, hash, ACL) in its index revision and chunks.
 * A policy change calls this to bring that copy up to date. The owner DAO of the index tables implements it, so the
 * index tables keep one writer while the common layer does not depend on the index code.
 */
public interface IndexPolicyPort {
    /** The active index revision and chunks of these documents take their current policy. */
    void syncPolicies(UUID organization, List<UUID> resources);
}
