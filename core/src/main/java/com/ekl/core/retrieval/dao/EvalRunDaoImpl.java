// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S091] 2026-12-30 표 소유: EvaluationDaoImpl에서 나눔. 평가 실행의 소유 DAO
package com.ekl.core.retrieval.dao;

import java.util.UUID;

import com.ekl.core.retrieval.EvalRun;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class EvalRunDaoImpl extends BaseDao<EvalRun> implements EvalRunDao {
    private final JdbcClient jdbc;

    EvalRunDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("eval.eval_runs", EvalRun.class).open().organization(null).version(null));
        this.jdbc = jdbc;
    }

    @Override
    public UUID startRun(UUID set, UUID pipeline, String environment, UUID startedBy, String triagePrompt) {
        return insertReturning(Values.of()
                .orNull("eval_set_id", set)
                .orNull("pipeline_version_id", pipeline)
                .json("environment_json", environment)
                .orNull("started_by", startedBy)
                .orNull("triage_prompt_id", triagePrompt), "id", UUID.class);
    }

    @Override
    public void finishRun(UUID run, String verdict, String metrics, String criteria, int leaks, boolean securityPassed) {
        updateWhere(Values.of("verdict", verdict)
                .json("metrics", metrics)
                .json("gate_criteria", criteria)
                .and("acl_leak_count", leaks)
                .and("security_passed", securityPassed)
                .now("finished_at"), Values.of("id", run)
                .and("verdict", "PENDING"));
    }
}
