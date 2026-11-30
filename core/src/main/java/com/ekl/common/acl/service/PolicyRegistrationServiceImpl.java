// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
// [S002] 2026-11-26 VOC·Case 기능 구현
// [S007] 2026-11-29 교차 부서 VOC 분류·Case 연결 시 정책 재계산
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.common.acl.service;

import com.ekl.common.acl.ResourcePolicyRegistration;
import com.ekl.common.acl.RegistrationPolicyPreview;
import com.ekl.common.acl.blo.PolicyRegistrationBlo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class PolicyRegistrationServiceImpl implements PolicyRegistrationService {
    private final PolicyRegistrationBlo blo;

    PolicyRegistrationServiceImpl(PolicyRegistrationBlo blo) {
        this.blo = blo;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RegistrationPolicyPreview preview(ResourcePolicyRegistration registration) {
        return blo.preview(registration);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void register(ResourcePolicyRegistration registration) {
        blo.register(registration);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean recalculate(ResourcePolicyRegistration registration) {
        return blo.recalculate(registration);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void rehome(ResourcePolicyRegistration registration) {
        blo.rehome(registration);
    }
}
