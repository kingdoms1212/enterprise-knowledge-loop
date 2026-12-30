// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S091] 2026-12-30 표 소유: EvaluationDaoImpl에서 나눔. 평가 실행의 소유 DAO
package com.ekl.core.retrieval.dao;

import java.util.UUID;

import com.ekl.core.retrieval.EvalRun;
import com.ekl.framework.dao.TableDao;

/** The owner of evaluation runs: started PENDING, finished once with a verdict. */
public interface EvalRunDao extends TableDao<EvalRun> {

    /** triagePrompt: the triage prompt a CLASSIFY run measures, null for other runs. */
    UUID startRun(UUID set, UUID pipeline, String environment, UUID startedBy, String triagePrompt);

    void finishRun(UUID run, String verdict, String metrics, String criteria, int leaks, boolean securityPassed);
}
