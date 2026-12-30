// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S031] 2026-11-30 보완 필요 피드백 지식화 후보와 지식 개정 초안
package com.ekl.core.knowledge.dao;

import java.util.Optional;
import java.util.UUID;

public interface KnowledgeRevisionDao {
    /** The open (DRAFT or REVIEW) version of the knowledge, if one exists. */
    Optional<UUID> openVersion(UUID knowledge);

}
