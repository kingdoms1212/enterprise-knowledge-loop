// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S102] 2027-01-01 업무 패키지 순환 끊기: 이 패키지가 정한 인터페이스를 다른 패키지(의존하는 쪽)가 구현
package com.ekl.core.issue;

import java.util.UUID;

/** Records that a closed issue reused a knowledge version (implemented by the knowledge DAO). */
public interface KnowledgeReuse {
    void recordReuse(UUID knowledgeVersion, UUID issue, UUID decision, String reason, UUID actor);
}
