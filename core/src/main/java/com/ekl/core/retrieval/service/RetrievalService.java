// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S001] 2026-11-25 서버 코드 (core) 1차 구현
package com.ekl.core.retrieval.service;

import java.util.List;
import com.ekl.common.acl.ResourceSearchScope;

import com.ekl.core.retrieval.KeywordHit;

public interface RetrievalService {
    List<KeywordHit> searchKeywords(ResourceSearchScope scope, String tokens, int limit);
}
