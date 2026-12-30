// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 출처 자료(intake.source_datasets) 한 줄
package com.ekl.core.issue;

import java.util.UUID;

/** Where received VOCs come from (internal intake, CSV, synthetic demo) and what they may be used for. */
public record SourceDataset(UUID id, String sourceType, String name) {
}
