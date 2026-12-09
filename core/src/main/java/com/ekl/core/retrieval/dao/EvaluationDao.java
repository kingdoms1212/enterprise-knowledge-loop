// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
package com.ekl.core.retrieval.dao;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.auth.SessionContext;
import com.ekl.core.retrieval.Evaluation;

public interface EvaluationDao {
    Optional<UUID> user(UUID organization, String employeeNo);
    /** Published documents and active knowledge versions of the organization with exactly this title. */
    Map<String, List<UUID>> sourcesByTitle(UUID organization, Collection<String> titles);
    Optional<Evaluation.SetSummary> set(String task, String split, int version);
    Optional<byte[]> setHash(UUID set);
    /** Group keys already used by a set of the other split (DEV and HOLDOUT must never share a group). */
    List<String> groupsInOtherSplit(Collection<String> groups, String split);
    UUID insertSet(String task, String split, int version, byte[] hash);
    void insertItem(UUID set, Evaluation.Item item, String expectedStatus, UUID reviewer);
    List<Evaluation.SetSummary> sets(UUID organization);
    List<Evaluation.Item> items(UUID set, UUID organization);
    /** The evaluation subject as a session: the user's first active assignment, like a login would pick it. */
    Optional<SessionContext> subject(UUID organization, UUID user);
    List<Evaluation.Coverage> coverage(UUID organization);
    UUID startRun(UUID set, UUID pipeline, String environment, UUID startedBy);
    void finishRun(UUID run, String verdict, String metrics, String criteria, int leaks, boolean securityPassed);
}
