// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S091] 2026-12-30 표 소유: FolderCommandDao를 합쳐 폴더 표의 유일한 쓰기 DAO로
// [S102] 2027-01-01 업무 패키지 순환 끊기: 다른 영역 DAO 대신 이 영역이 정한 인터페이스(포트)로 주입, 쓰지 않는 다른 영역 import 정리
package com.ekl.common.folder.dao;

import com.ekl.common.acl.FolderPlacement;
import com.ekl.common.folder.LockedFolder;
import com.ekl.common.folder.FolderSummary;
import com.ekl.framework.dao.TableDao;
import java.util.Optional;
import java.util.UUID;

public interface FolderDao extends TableDao<FolderSummary>, FolderPlacement {

    Optional<LockedFolder> lock(UUID organization, UUID folder);

    void add(UUID organization, UUID id, UUID department, UUID parent, String name, UUID actor);

    void rename(UUID id, String name);

    /** The folder moves under another parent (policy change). */
    void move(UUID id, UUID parent);

    boolean archiveEmpty(UUID id, UUID actor);

    /**
     * Folder parent and document folder keys are checked at the end of the statement group while a department's
     * tree moves to its successor (deferred), and at once again after it (immediate).
     */
    void deferTreeChecks(boolean deferred);

    /** Folders of the resolved succession items now belong to the successor. */
    void transferBySuccession(UUID event, UUID successor);

}
