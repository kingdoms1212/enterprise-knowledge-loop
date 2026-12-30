// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 DocumentQueryDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.retrieval;

import com.ekl.common.acl.SearchFilter;
import com.ekl.core.retrieval.DocumentQuery.Hit;
import com.ekl.core.retrieval.DocumentQuery.Pipeline;
import com.ekl.core.retrieval.DocumentQuery.Response;
import com.ekl.core.retrieval.DocumentQuery.Trace;
import com.ekl.framework.session.SessionContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** [S083] A chunk of the same index revision and ACL as a sent chunk, with its distance from it. */
public record DocumentNeighbor(UUID hit, UUID chunk, int ordinal, int distance, String text) {
}
