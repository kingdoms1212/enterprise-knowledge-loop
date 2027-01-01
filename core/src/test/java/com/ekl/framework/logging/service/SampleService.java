// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S108] 2027-01-01 로그 AOP 시험용 Service: 로그는 Service 인터페이스 경계(service 패키지, *Service 인터페이스)에 걸림
package com.ekl.framework.logging.service;

public interface SampleService {
    void work();

    void refuse();

    void crash();

    void callInner();
}
