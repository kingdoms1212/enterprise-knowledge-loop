// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S073] 2026-12-28 AI 초안 원안: 모델 호출은 트랜잭션 밖, AI 원안과 사람 수정본 분리, 실패 시 재시도·틀 초안
// [S108] 2027-01-01 IssueKnowledgeBlo 안의 중첩 타입을 모델 패키지로(flow가 BLO 타입을 보지 않게)
package com.ekl.core.knowledge;

import java.util.UUID;

import com.ekl.common.support.RequestedDraft;
import com.ekl.core.ai.KnowledgeDraftPort;

/** What the model gets: only the closed issue's own record, read while the issue was locked. */
public record IssueKnowledgeDraftWork(RequestedDraft request, UUID organization, UUID issue, long revision,
                                      String prompt, KnowledgeDraftPort.Material material) {
}
