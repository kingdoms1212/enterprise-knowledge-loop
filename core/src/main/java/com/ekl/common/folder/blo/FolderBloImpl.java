// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S101] 2027-01-01 상속 없이 조합으로: BaseBlo·BaseService 대신 DAO·BLO 인터페이스를 주입받아 기본 조회를 직접 부름
package com.ekl.common.folder.blo;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.folder.FolderSummary;
import com.ekl.common.folder.dao.FolderDao;
import com.ekl.framework.dao.ReadScope;
import org.springframework.stereotype.Component;

@Component
class FolderBloImpl implements FolderBlo {
    private final FolderDao dao;

    FolderBloImpl(FolderDao dao) {
        this.dao = dao;
    }

    @Override
    public Optional<FolderSummary> findReadable(UUID id, ReadScope scope) {
        return ReadScope.isFor(scope, id) ? dao.findReadable(scope) : Optional.empty();
    }
}
