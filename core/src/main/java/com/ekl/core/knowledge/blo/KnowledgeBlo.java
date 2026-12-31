// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S107] 2027-01-01 객체별 기본 조회(BaseBlo): 권한 판정 → 행 조회 → 열람 감사, 목록은 권한 조건 + 검색 + 쪽
package com.ekl.core.knowledge.blo;

import com.ekl.framework.blo.BaseBlo;
import com.ekl.core.knowledge.KnowledgeVersionSummary;

/** The base reads of KnowledgeVersionSummary rows (the template does them; see BaseBloImpl). */
public interface KnowledgeBlo extends BaseBlo<KnowledgeVersionSummary> {
}
