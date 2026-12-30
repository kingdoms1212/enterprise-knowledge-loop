// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S090] 2026-12-30 Base 구조(BaseDao·BaseBlo·BaseService)로 기본 조회
package com.ekl.common.folder.service;

import com.ekl.common.folder.FolderSummary;
import com.ekl.common.folder.blo.FolderBlo;
import com.ekl.framework.service.BaseService;
import org.springframework.stereotype.Service;

@Service
class FolderServiceImpl extends BaseService<FolderSummary> implements FolderService {
    FolderServiceImpl(FolderBlo blo) {
        super(blo);
    }
}
