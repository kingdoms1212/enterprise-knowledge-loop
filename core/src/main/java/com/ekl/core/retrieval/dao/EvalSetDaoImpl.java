// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S054] 2026-12-09 후보 파이프라인 색인과 평가 관문 실행
// [S091] 2026-12-30 표 소유: EvaluationDaoImpl에서 나눔. 평가 묶음·문항·문항 근거의 소유 DAO
package com.ekl.core.retrieval.dao;

import java.util.Optional;
import java.util.UUID;

import com.ekl.core.retrieval.EvalSet;
import com.ekl.core.retrieval.Evaluation;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class EvalSetDaoImpl extends BaseDao<EvalSet> implements EvalSetDao {
    private final JdbcClient jdbc;

    EvalSetDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("eval.eval_sets", EvalSet.class).open().organization(null).version(null)
                .owns("eval.eval_items", "eval.eval_item_sources"));
        this.jdbc = jdbc;
    }

    @Override
    public Optional<byte[]> setHash(UUID set) {
        return jdbc.sql("select fixtures_hash from eval.eval_sets where id = :id").param("id", set).query(byte[].class).optional();
    }

    @Override
    public int maxVersion(String task, String split) {
        return jdbc.sql("select coalesce(max(version), 0) from eval.eval_sets where task = :task and split = :split")
                .param("task", task).param("split", split).query(Integer.class).single();
    }

    @Override
    public void lockDevSets() {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended('eval-dev-sets', 0))").query((row, i) -> 1).list();
    }

    @Override
    public UUID insertSet(String task, String split, int version, byte[] hash) {
        return insertReturning(Values.of("task", task).and("split", split).and("version", version)
                .and("fixtures_hash", hash), "id", UUID.class);
    }

    @Override
    public UUID insertItem(UUID set, Evaluation.Item item, String expectedStatus, UUID reviewer) {
        // [고유 SQL] 고친 행을 돌려받음(returning)
        return jdbc.sql("""
                insert into eval.eval_items (eval_set_id, group_key, question, access_subject, expected_sources,
                    forbidden_sources, expected_status, reviewed_by, attack_canary, expected_type, expected_department_id)
                values (:set, :group, :question, :subject, to_jsonb(cast(:expected as text[])),
                    to_jsonb(cast(:forbidden as text[])), :status, :reviewer, :canary, :type, :department)
                returning id
                """).param("set", set).param("group", item.group()).param("question", item.question())
                .param("subject", item.subject())
                .param("expected", item.expected().stream().map(UUID::toString).toArray(String[]::new))
                .param("forbidden", item.forbidden().stream().map(UUID::toString).toArray(String[]::new))
                .param("status", expectedStatus).param("reviewer", reviewer).param("canary", item.canary())
                .param("type", item.expectedType()).param("department", item.expectedDepartment())
                .query(UUID.class).single();
    }

    @Override
    public void copyItem(UUID item, UUID set) {
        // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
        var copy = jdbc.sql("""
                insert into eval.eval_items (eval_set_id, group_key, question, access_subject, expected_sources,
                    forbidden_sources, expected_status, reviewed_by, attack_canary, expected_type, expected_department_id)
                select :set, group_key, question, access_subject, expected_sources, forbidden_sources, expected_status,
                       reviewed_by, attack_canary, expected_type, expected_department_id
                  from eval.eval_items where id = :item
                returning id
                """).param("set", set).param("item", item).query(UUID.class).single();
        // [고유 SQL] 다른 표에서 골라 넣음(insert-select)
        jdbc.sql("""
                insert into eval.eval_item_sources (eval_item_id, feedback_id, approved_by, approved_at)
                select :copy, feedback_id, approved_by, approved_at from eval.eval_item_sources where eval_item_id = :item
                """).param("copy", copy).param("item", item).update();
    }

    @Override
    public void insertItemSource(UUID item, UUID feedback, UUID approver) {
        owned("eval.eval_item_sources").insert(Values.of()
                .orNull("eval_item_id", item)
                .orNull("feedback_id", feedback)
                .orNull("approved_by", approver));
    }
}
