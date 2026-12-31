// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S003] 2026-11-27 Core–AI 문서 파싱 및 더미 생성 연동
// [S004] 2026-11-27 문서 색인 및 권한 기반 질의 API 구현
// [S060] 2026-12-09 BLO 패키지에서 작업자로 옮김: 단계별 Service 트랜잭션을 부르고 AI 호출은 트랜잭션 밖에서 함
// [S097] 2027-01-01 원본 저장소는 BlobStore 인터페이스로 주입, SHA-256은 framework Hashes
// [S104] 2027-01-01 구현 클래스 직접 주입을 인터페이스 주입으로(인터페이스+구현 Impl로 나눔)
package com.ekl.core.job;

interface DocumentParseWorker {
    void processNext();
}
