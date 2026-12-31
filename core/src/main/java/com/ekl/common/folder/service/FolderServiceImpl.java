// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
// [S101] 2027-01-01 상속 없이 조합으로: BaseBlo·BaseService 대신 DAO·BLO 인터페이스를 주입받아 기본 조회를 직접 부름
package com.ekl.common.folder.service;

import java.util.Optional;
import java.util.UUID;

import com.ekl.common.folder.FolderSummary;
import com.ekl.common.folder.blo.FolderBlo;
import com.ekl.framework.dao.ReadScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class FolderServiceImpl implements FolderService {
    private final FolderBlo blo;

    FolderServiceImpl(FolderBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FolderSummary> findReadable(UUID id, ReadScope scope) {
        return blo.findReadable(id, scope);
    }
}
