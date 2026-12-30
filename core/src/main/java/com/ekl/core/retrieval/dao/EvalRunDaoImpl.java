// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S091] 2026-12-30 표 소유: EvaluationDaoImpl에서 나눔. 평가 실행의 소유 DAO
package com.ekl.core.retrieval.dao;

import java.util.UUID;

import com.ekl.core.retrieval.EvalRun;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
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
        return jdbc.sql("""
                insert into eval.eval_runs (eval_set_id, pipeline_version_id, environment_json, started_by, triage_prompt_id)
                values (:set, :pipeline, cast(:environment as jsonb), :by, :prompt) returning id
                """).param("set", set).param("pipeline", pipeline).param("environment", environment).param("by", startedBy)
                .param("prompt", triagePrompt).query(UUID.class).single();
    }

    @Override
    public void finishRun(UUID run, String verdict, String metrics, String criteria, int leaks, boolean securityPassed) {
        jdbc.sql("""
                update eval.eval_runs set verdict = :verdict, metrics = cast(:metrics as jsonb),
                       gate_criteria = cast(:criteria as jsonb), acl_leak_count = :leaks, security_passed = :security,
                       finished_at = now()
                 where id = :id and verdict = 'PENDING'
                """).param("id", run).param("verdict", verdict).param("metrics", metrics).param("criteria", criteria)
                .param("leaks", leaks).param("security", securityPassed).update();
    }
}
