// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S005] 2026-11-28 세션 필터 및 문서 기반 지식 결재·배포 구현
// [S022] 2026-11-29 배포 대상 미리보기
// [S034] 2026-11-30 배포 대상 하위 포함·제외 규칙 저장과 추가 배포
// [S090] 2026-12-30 호출 방향 정리: 공통 기능은 BLO로 부르고, 세션은 Service 입구에서 꺼내 받음
package com.ekl.core.distribution.blo;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
import com.ekl.framework.blo.CommandResult;
import com.ekl.core.distribution.DistributionPlan;
import com.ekl.core.distribution.DistributionPreview;

public interface DistributionCommandBlo {
    CommandResult create(SessionContext session, String key, DistributionPlan input);
    DistributionPreview.Result preview(SessionContext session, DistributionPreview.Request input);

    java.util.List<com.ekl.core.distribution.TargetDepartmentNode> departments(SessionContext session);
    CommandResult redeliver(SessionContext session, UUID id, String key);

    OffsetDateTime acknowledge(SessionContext session, UUID id);

    void planAutomatic(SessionContext session, UUID version, UUID department, String reason);
    UUID queueAutomatic(SessionContext session, UUID version);

    void withdrawVersion(SessionContext session, UUID version);
}
