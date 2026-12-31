// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S095] 2026-12-31 Controller 요청·응답 DTO와 변환: 모델 대신 이 DTO를 주고받음(JSON 모양은 모델과 같음)
package com.ekl.core.retrieval.controller;

/** RagTrace.Source의 응답 JSON 모양(칸·이름 같음). */
record RagTraceSourceResponse(String stage,
                              int rank,
                              Float score,
                              Integer keywordRank,
                              Integer vectorRank,
                              String citationKey,
                              String chunkRef,
                              String resourceType,
                              boolean readable,
                              String title,
                              Integer versionNumber,
                              String snippet,
                              Integer graphHops,
                              RagTracePathResponse path) {
}
