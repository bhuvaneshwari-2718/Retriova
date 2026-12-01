package com.retriova.lab;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;
import static com.retriova.lab.ConnectedModels.*;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Repository
class IntegrationRepository {
    private final JdbcTemplate sql;
    private static final RowMapper<Profile> PROFILE = (rs, row) -> new Profile(rs.getString("id"),
            rs.getString("name"), rs.getString("method"), rs.getString("path"), rs.getString("request_json"),
            rs.getString("test_label"), rs.getString("key_header"));

    record Entry(String id, String name, String description, Target target, String origin, Connection connection) {}

    IntegrationRepository(JdbcTemplate sql) { this.sql = sql; }

    List<Entry> list(String workspace) {
        return sql.query("SELECT * FROM integrations WHERE workspace=? AND active ORDER BY name,id LIMIT 100",
                this::entry, workspace);
    }

    Entry get(String workspace, String id) {
        return sql.query("SELECT * FROM integrations WHERE workspace=? AND id=? AND active", this::entry, workspace, id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Integration not found"));
    }

    Entry create(String workspace, Registration input) {
        var id = UUID.randomUUID().toString();
        sql.update("""
            INSERT INTO integrations(id,workspace,name,description,target,base_url,active,connection)
            VALUES (?,?,?,?,?,?,TRUE,'UNCHECKED')
            """, id, workspace, input.name().strip(), input.description().strip(), input.target().name(), input.baseUrl());
        return get(workspace, id);
    }

    void edit(String workspace, String id, Registration input) {
        sql.update("UPDATE integrations SET name=?,description=? WHERE workspace=? AND id=? AND active",
                input.name().strip(), input.description().strip(), workspace, id);
    }

    void connection(String workspace, String id, Connection connection) {
        sql.update("UPDATE integrations SET connection=? WHERE workspace=? AND id=?", connection.name(), workspace, id);
    }

    void archive(String workspace, String id) {
        sql.update("UPDATE integrations SET active=FALSE WHERE workspace=? AND id=?", workspace, id);
    }

    List<Profile> profiles(String workspace, String integration) {
        return sql.query("""
            SELECT * FROM api_test_profiles WHERE workspace=? AND integration_id=? AND active ORDER BY name,id LIMIT 100
            """, PROFILE, workspace, integration);
    }

    Profile profile(String workspace, String integration, String id) {
        return sql.query("SELECT * FROM api_test_profiles WHERE workspace=? AND integration_id=? AND id=? AND active",
                PROFILE, workspace, integration, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Test profile not found"));
    }

    Profile saveProfile(String workspace, String integration, String id, ProfileInput input) {
        if (id == null) {
            id = UUID.randomUUID().toString();
            sql.update("""
                INSERT INTO api_test_profiles(id,workspace,integration_id,name,method,path,request_json,test_label,key_header,active)
                VALUES (?,?,?,?,?,?,?,?,?,TRUE)
                """, id, workspace, integration, input.name().strip(), input.method(), input.path(),
                    input.requestJson(), input.testLabel(), input.keyHeader());
        } else {
            sql.update("""
                UPDATE api_test_profiles SET name=?,method=?,path=?,request_json=?,test_label=?,key_header=?
                WHERE workspace=? AND integration_id=? AND id=? AND active
                """, input.name().strip(), input.method(), input.path(), input.requestJson(),
                    input.testLabel(), input.keyHeader(), workspace, integration, id);
        }
        return profile(workspace, integration, id);
    }

    void archiveProfile(String workspace, String integration, String id) {
        sql.update("UPDATE api_test_profiles SET active=FALSE WHERE workspace=? AND integration_id=? AND id=?",
                workspace, integration, id);
    }

    private Entry entry(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        return new Entry(row.getString("id"), row.getString("name"), row.getString("description"),
                Target.valueOf(row.getString("target")), row.getString("base_url"), Connection.valueOf(row.getString("connection")));
    }
}
