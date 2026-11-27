package com.retriova.lab;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ApiModels.*;
import static com.retriova.lab.ConnectedModels.*;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Repository
class ConnectedRunRepository {
    private final JdbcTemplate sql;
    private final ObjectMapper json;

    ConnectedRunRepository(JdbcTemplate sql, ObjectMapper json) { this.sql = sql; this.json = json; }

    void save(String workspace, RunResult run) {
        try {
            sql.update("""
                INSERT INTO connected_runs
                  (id,workspace,integration_id,profile_id,integration_name,profile_name,scenario,mode,execution,
                   verification,attempts,expected_records,verified_records,duplicates,prevented,duration_ms,created_at,evidence)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, run.id(), workspace, run.integrationId(), run.profileId(), run.integrationName(), run.profileName(),
                    run.scenario().name(), run.mode(), run.execution().name(), run.verification().name(), run.attempts(),
                    run.expectedRecords(), run.verifiedRecords(), run.duplicates(), run.prevented(), run.durationMs(),
                    java.time.LocalDateTime.ofInstant(run.createdAt(), java.time.ZoneOffset.UTC), json.writeValueAsString(run.evidence()));
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Cannot serialize connected run evidence", failure);
        }
    }

    List<RunResult> list(String workspace, String integration, int size, int offset) {
        var arguments = new ArrayList<Object>();
        arguments.add(workspace);
        String filter = "";
        if (integration != null) {
            filter = " AND integration_id=?";
            arguments.add(integration);
        }
        arguments.add(size);
        arguments.add(offset);
        return sql.query("SELECT * FROM connected_runs WHERE workspace=?" + filter +
                " ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?", this::read, arguments.toArray());
    }

    RunResult get(String workspace, String id) {
        return sql.query("SELECT * FROM connected_runs WHERE workspace=? AND id=?", this::read, workspace, id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Connected experiment not found"));
    }

    Overview overview(String workspace) {
        Totals totals = sql.queryForObject("""
            SELECT COUNT(*), COALESCE(SUM(execution='PASSED'),0), COALESCE(SUM(execution='FAILED'),0),
                COALESCE(SUM(verification='VERIFIED'),0), COALESCE(SUM(verification='UNVERIFIED'),0),
                COALESCE(SUM(verification='INCONCLUSIVE'),0), COALESCE(SUM(duplicates),0), COALESCE(SUM(prevented),0)
            FROM connected_runs WHERE workspace=?
            """, (rs, row) -> new Totals(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5),
                rs.getLong(6), rs.getLong(7), rs.getLong(8)), workspace);
        var breakdown = sql.query("""
            SELECT scenario, SUM(demo), SUM(connected) FROM (
                SELECT scenario, COUNT(*) AS demo, 0 AS connected FROM experiments WHERE workspace=? GROUP BY scenario
                UNION ALL
                SELECT scenario, 0, COUNT(*) FROM connected_runs WHERE workspace=? GROUP BY scenario
            ) counts GROUP BY scenario ORDER BY scenario
            """, (rs, row) -> new Breakdown(Scenario.valueOf(rs.getString(1)), rs.getLong(2), rs.getLong(3)),
                workspace, workspace);
        return new Overview(totals, breakdown);
    }

    boolean hasSampleIntegration(String workspace) {
        return Boolean.TRUE.equals(sql.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM integrations WHERE workspace=? AND target='SAMPLE')
            """, Boolean.class, workspace));
    }

    void delete(String workspace) {
        sql.update("DELETE FROM connected_runs WHERE workspace=?", workspace);
        sql.update("DELETE FROM api_test_profiles WHERE workspace=?", workspace);
        sql.update("DELETE FROM integrations WHERE workspace=?", workspace);
    }

    private RunResult read(ResultSet row, int index) throws SQLException {
        try {
            return new RunResult(row.getString("id"), row.getString("integration_id"), row.getString("profile_id"),
                    row.getString("integration_name"), row.getString("profile_name"),
                    Scenario.valueOf(row.getString("scenario")), row.getString("mode"),
                    State.valueOf(row.getString("execution")), Conclusion.valueOf(row.getString("verification")),
                    row.getInt("attempts"), row.getObject("expected_records", Integer.class),
                    row.getObject("verified_records", Integer.class), row.getInt("duplicates"), row.getInt("prevented"),
                    row.getLong("duration_ms"), row.getObject("created_at", java.time.LocalDateTime.class)
                            .toInstant(java.time.ZoneOffset.UTC), json.readValue(row.getString("evidence"), Evidence.class));
        } catch (JsonProcessingException failure) {
            throw new SQLException("Invalid stored connected run evidence", failure);
        }
    }
}
