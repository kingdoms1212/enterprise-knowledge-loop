// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao): 권한 조건은 판정 결과(ReadScope)가 붙임
package com.ekl.common.document.dao;

import java.util.List;
import java.util.Optional;

import com.ekl.common.document.DocumentRow;
import com.ekl.common.document.DocumentSummary;
import com.ekl.common.document.DocumentVersionSummary;
import com.ekl.framework.dao.ReadScope;
import com.ekl.framework.dao.TableDao;

public interface DocumentDao extends TableDao<DocumentRow> {
    /** The document with its current version, under the decision. */
    Optional<DocumentSummary> findSummary(ReadScope scope);

    List<DocumentVersionSummary> findVersions(ReadScope scope);
}
