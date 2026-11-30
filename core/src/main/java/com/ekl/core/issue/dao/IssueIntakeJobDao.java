// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S006] 2026-11-29 VOC·Case 지식화 및 운영·하이브리드 검색 구현
// [S023] 2026-11-29 VOC와 Case를 이슈 하나로 통합
package com.ekl.core.issue.dao;

import java.util.Optional;
import java.util.UUID;

public interface IssueIntakeJobDao {
    record Event(UUID id, UUID voice) {}
    record Input(String title, String blob, byte[] hash, UUID department, String urgency) {}

    Optional<Event> lockNext();
    Optional<Input> lockInput(Event event);
    void cleaned(Event event, String title, String text, String type, String urgency, UUID department);
    void quarantine(Event event, String piiStatus);
    void finish(Event event, String status, String error);
}
