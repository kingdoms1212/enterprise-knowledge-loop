// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao): 권한 조건은 판정 결과(ReadScope)가 붙임
// [S107] 2027-01-01 문서 객체의 기본 조회(BaseBlo: get·list)를 이어받음
package com.ekl.common.document.blo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.framework.dao.ReadScope;

public interface DocumentBlo extends com.ekl.framework.blo.BaseBlo<com.ekl.common.document.DocumentRow> {
    List<DocumentVersionSummary> findReadableVersions(UUID id, ReadScope scope);

    Optional<DocumentSummary> findReadable(UUID id, ReadScope scope);
}
