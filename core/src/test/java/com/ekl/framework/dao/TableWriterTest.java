// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S093] 2026-12-31 Base 구조: 소유 표 기본 쓰기 SQL(넣기·충돌 무시·upsert·조건 수정·삭제)과 칸 검사
// [S096] 2026-12-31 조건이 맞을 때만 넣기(insert-select ... where)
package com.ekl.framework.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class TableWriterTest {
    private final TableWriter writer = new TableWriter(null, "ops.sample",
            () -> Set.of("id", "state", "note", "meta", "attempts", "updated_at", "row_version"));

    @Test
    void insertBindsValuesAndLeavesPlainNullsToTheDefault() {
        var statement = writer.insertStatement(Values.of("id", 1).and("state", null).orNull("note", null)
                .json("meta", "{\"a\":1}").now("updated_at"), "");
        assertThat(statement.sql()).isEqualTo(
                "insert into ops.sample (id, note, meta, updated_at) values (:id, :note, cast(:meta as jsonb), now())");
        assertThat(statement.parameters()).containsEntry("id", 1).containsEntry("note", null)
                .containsEntry("meta", "{\"a\":1}").doesNotContainKey("state");
    }

    @Test
    void conflictsAreNamedColumns() {
        assertThat(writer.ignoreStatement(Values.of("id", 1), "id").sql())
                .endsWith(" on conflict (id) do nothing");
        assertThat(writer.ignoreStatement(Values.of("id", 1)).sql()).endsWith(" on conflict do nothing");
        assertThat(writer.upsertStatement(Values.of("id", 1).and("state", "A"), List.of("id"), "state").sql())
                .endsWith(" on conflict (id) do update set state = excluded.state");
        assertThatThrownBy(() -> writer.ignoreStatement(Values.of("id", 1), "nope"))
                .hasMessageContaining("has no column nope");
    }

    @Test
    void updateAndDeleteNeedAConditionAndCheckColumns() {
        var statement = writer.updateStatement(Values.of("state", "DONE").increment("attempts").orNull("note", null),
                Values.of("id", 7).isNull("updated_at"));
        assertThat(statement.sql()).isEqualTo("update ops.sample set state = :s_state, attempts = attempts + 1, "
                + "note = :s_note where id = :w_id and updated_at is null");
        assertThat(statement.parameters()).containsEntry("s_state", "DONE").containsEntry("w_id", 7)
                .containsEntry("s_note", null);
        assertThat(writer.deleteStatement(Values.of("id", 7)).sql()).isEqualTo("delete from ops.sample where id = :w_id");
        assertThatThrownBy(() -> writer.updateStatement(Values.of("state", "X"), Values.of()))
                .hasMessageContaining("needs a condition");
        assertThatThrownBy(() -> writer.deleteStatement(Values.of("drop table x", 1)))
                .hasMessageContaining("not a column name");
    }

    @Test
    void conditionalInsertIsOneStatementWithItsOwnParameters() {
        var statement = writer.ignoreIfStatement(Values.of("id", 1).and("state", "A"),
                "exists (select 1 from ops.other where id = :c_other)", java.util.Map.of("c_other", 9), "id");
        assertThat(statement.sql()).isEqualTo("insert into ops.sample (id, state) select :id, :state"
                + " where exists (select 1 from ops.other where id = :c_other) on conflict (id) do nothing");
        assertThat(statement.parameters()).containsEntry("id", 1).containsEntry("state", "A").containsEntry("c_other", 9);
        assertThatThrownBy(() -> writer.ignoreIfStatement(Values.of("id", 1), "true", java.util.Map.of("id", 2)))
                .hasMessageContaining("named c_*");
        assertThatThrownBy(() -> writer.ignoreIfStatement(Values.of("id", 1), " ", java.util.Map.of()))
                .hasMessageContaining("no condition");
    }
}
