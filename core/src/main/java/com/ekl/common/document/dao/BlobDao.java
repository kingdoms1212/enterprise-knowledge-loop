// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 저장된 파일 표(intake.blobs)의 유일한 쓰기 DAO(문서 판·VOC 원문이 함께 씀)
package com.ekl.common.document.dao;

import java.util.UUID;

/** The owner of stored file records; document versions and raw VOC texts both point at one. */
public interface BlobDao {
    /** A new active file in {@code zone}. */
    void add(String blobKey, byte[] sha256, long size, String mime, String zone, UUID actor);
}
