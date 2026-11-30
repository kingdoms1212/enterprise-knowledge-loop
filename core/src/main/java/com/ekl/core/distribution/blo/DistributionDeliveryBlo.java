// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S012] 2026-11-29 배포 작업자 실패 격리와 재시도
package com.ekl.core.distribution.blo;

import java.util.Optional;

import com.ekl.core.distribution.dao.DistributionDeliveryDao.Work;

public interface DistributionDeliveryBlo {
    Optional<Work> next();
    boolean deliver(Work work);
    void fail(Work work, String code);
}
