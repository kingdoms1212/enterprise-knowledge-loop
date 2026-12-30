// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S092] 2026-12-30 다른 객체가 쓰던 DistributionDao 안의 중첩 타입을 모델 패키지의 top-level 타입으로
package com.ekl.core.distribution;

import com.ekl.core.distribution.DistributionSummary;
import com.ekl.core.distribution.TargetDepartmentNode;
import com.ekl.framework.dao.TableDao;
import com.ekl.framework.session.SessionContext;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record DistributionWork(UUID eventId, UUID distributionId, UUID versionId, UUID organizationId, String previousState) {
}
