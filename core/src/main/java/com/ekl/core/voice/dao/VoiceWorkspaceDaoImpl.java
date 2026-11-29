package com.ekl.core.voice.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.ekl.common.acl.ResourceReadScope;
import com.ekl.core.voice.VoiceWorkspace;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class VoiceWorkspaceDaoImpl implements VoiceWorkspaceDao {
    private static final String FIELDS = """
            v.id, case when v.pii_status = 'CLEANED' then v.clean_title end as title,
            v.channel, v.pii_status, v.triage_status, v.received_at,
            exists (select 1 from intake.source_datasets ds where ds.id = v.dataset_id
                     and ds.source_type = 'SYNTHETIC') as synthetic
            """;
    private static final String FROM = " from intake.voices v join iam.resource_policies p on p.resource_id = v.id ";
    private static final String READABLE = """
             where v.organization_id = :organizationId and v.id = :resourceId and p.organization_id = :organizationId
               and p.acl_id = :aclId and p.policy_revision = :policyRevision and not p.blocked
            """;
    private final JdbcClient jdbc;

    VoiceWorkspaceDaoImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<UUID> candidates(UUID organization, UUID after, int limit) {
        return jdbc.sql("""
                select id from intake.voices where organization_id = :org
                   and (cast(:after as uuid) is null or id > :after)
                 order by id limit :limit
                """).param("org", organization).param("after", after).param("limit", limit).query(UUID.class).list();
    }

    @Override
    public Optional<VoiceWorkspace.Row> findRow(ResourceReadScope scope) {
        return jdbc.sql("select " + FIELDS + FROM + READABLE)
                .params(scope.sqlParameters()).query((result, index) -> row(result)).optional();
    }

    @Override
    public Optional<VoiceWorkspace.Detail> findDetail(ResourceReadScope scope, boolean canTriage, boolean canReadRaw) {
        return jdbc.sql("select " + FIELDS + """
                       , case when v.pii_status = 'CLEANED' then v.clean_text end as clean_text,
                       v.product_code, v.urgency_hint, v.row_version,
                       a.output_json ->> 'type_suggested' as proposed_type,
                       a.output_json ->> 'urgency_suggested' as proposed_urgency,
                       a.output_json ->> 'primary_department_id' as proposed_department,
                       a.output_json ->> 'mode' as proposal_mode
                """ + FROM + """
                    left join lateral (
                        select output_json from casework.ai_analyses
                         where voice_id = v.id and task = 'CLASSIFY' and status = 'SUCCEEDED'
                         order by created_at desc, id desc limit 1
                    ) a on v.pii_status = 'CLEANED'
                """ + READABLE).params(scope.sqlParameters())
                .query((result, index) -> new VoiceWorkspace.Detail(row(result), result.getString("clean_text"),
                        result.getString("product_code"), result.getString("urgency_hint"), result.getLong("row_version"),
                        canTriage && ("ANALYZED".equals(result.getString("triage_status"))
                                || "ANALYSIS_FAILED".equals(result.getString("triage_status"))), canReadRaw, proposal(result))).optional();
    }

    @Override
    public Optional<RawInput> rawInput(ResourceReadScope scope) {
        return jdbc.sql("select v.title, b.blob_key, b.sha256 " + FROM + """
                join intake.blobs b on b.blob_key = v.raw_blob_key and b.state = 'ACTIVE' and b.zone = 'RAW_SENSITIVE'
                """ + READABLE).params(scope.sqlParameters())
                .query((row, index) -> new RawInput(row.getString(1), row.getString(2), row.getBytes(3))).optional();
    }

    private VoiceWorkspace.Proposal proposal(ResultSet result) throws SQLException {
        var type = result.getString("proposed_type");
        var department = result.getString("proposed_department");
        return type == null ? null : new VoiceWorkspace.Proposal(type, result.getString("proposed_urgency"),
                department, result.getString("proposal_mode"));
    }

    private VoiceWorkspace.Row row(ResultSet rs) throws SQLException {
        return new VoiceWorkspace.Row(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("channel"),
                rs.getString("pii_status"), rs.getString("triage_status"), rs.getObject("received_at", OffsetDateTime.class),
                rs.getBoolean("synthetic"));
    }
}
