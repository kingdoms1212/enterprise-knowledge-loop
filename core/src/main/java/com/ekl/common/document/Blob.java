// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 저장된 파일(intake.blobs) 한 줄
package com.ekl.common.document;

/** A stored file: its key in the blob store, hash, size, type, zone (QUARANTINE, RAW_SENSITIVE, ...) and state. */
public record Blob(String blobKey, byte[] sha256, long sizeBytes, String mime, String zone, String state) {
}
