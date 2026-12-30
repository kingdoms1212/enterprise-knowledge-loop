// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S055] 2026-12-09 승인된 피드백을 평가 질문으로 승격(DEV 묶음)
package com.ekl.core.retrieval.dao;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.ekl.framework.session.SessionContext;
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
    UUID insertItem(UUID set, Evaluation.Item item, String expectedStatus, UUID reviewer);
    /** Answer feedback of the organization, newest first, with whether it already became an evaluation item. */
    List<Evaluation.FeedbackCandidate> feedbackCandidates(UUID organization);
    /** Author of answer feedback in the organization, and whether it was promoted already. */
    Optional<Map.Entry<UUID, Boolean>> answerFeedback(UUID organization, UUID feedback);
    /** Serializes promotions: each one writes the next DEV version. */
    void lockDevSets();
    int maxVersion(String task, String split);
    /** Copies one item into another set with the feedback it was promoted from, keeping the original approver. */
    void copyItem(UUID item, UUID set);
    void insertItemSource(UUID item, UUID feedback, UUID approver);
    List<Evaluation.SetSummary> sets(UUID organization);
    List<Evaluation.Item> items(UUID set, UUID organization);
    /** The evaluation subject as a session: the user's first active assignment, like a login would pick it. */
    Optional<SessionContext> subject(UUID organization, UUID user);
    List<Evaluation.Coverage> coverage(UUID organization);
    /** triagePrompt: the triage prompt a CLASSIFY run measures, null for other runs. */
    UUID startRun(UUID set, UUID pipeline, String environment, UUID startedBy, String triagePrompt);
    /** Active departments of the organization by name; a name may match several. */
    java.util.Map<String, List<UUID>> departmentsByName(UUID organization, java.util.Collection<String> names);
    /** The candidate list triage sends to the model, in the same order as the intake job. */
    List<com.ekl.core.issue.dao.IssueIntakeJobDao.Department> departments(UUID organization, int limit);
    void finishRun(UUID run, String verdict, String metrics, String criteria, int leaks, boolean securityPassed);
}
