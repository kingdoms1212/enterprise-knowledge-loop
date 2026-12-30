// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S091] 2026-12-30 표 소유: EvaluationDaoImpl에서 나눔. 평가 묶음·문항·문항 근거의 소유 DAO
package com.ekl.core.retrieval.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.core.retrieval.EvalSet;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.framework.dao.TableDao;

/** The owner of evaluation sets, their items and the approved feedback behind each item. */
public interface EvalSetDao extends TableDao<EvalSet> {

    Optional<byte[]> setHash(UUID set);

    int maxVersion(String task, String split);

    /** Serializes promotions: each one writes the next DEV version. */
    void lockDevSets();

    UUID insertSet(String task, String split, int version, byte[] hash);

    UUID insertItem(UUID set, Evaluation.Item item, String expectedStatus, UUID reviewer);

    /** Copies one item into another set with the feedback it was promoted from, keeping the original approver. */
    void copyItem(UUID item, UUID set);

    void insertItemSource(UUID item, UUID feedback, UUID approver);
}
