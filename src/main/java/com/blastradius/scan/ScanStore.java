package com.blastradius.scan;

import com.blastradius.model.DependencyGraph;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public class ScanStore implements SmartInitializingSingleton {
    public enum Status { QUEUED, RUNNING, COMPLETED, PARTIAL, FAILED }
    public record Summary(UUID id, String project, Status status, Instant createdAt,
                          Instant finishedAt, String failure) {}

    private static final String SUMMARY = "select id, project, status, created_at, finished_at, failure from scans";
    private static final RowMapper<Summary> ROW = (rs, n) -> {
        var end = rs.getObject("finished_at", OffsetDateTime.class);
        return new Summary(rs.getObject("id", UUID.class), rs.getString("project"),
                Status.valueOf(rs.getString("status")), rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                end == null ? null : end.toInstant(), rs.getString("failure"));
    };

    private final JdbcTemplate db;
    private final ObjectMapper json;

    public ScanStore(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    // A single worker process owns this database. Never silently resume a stale snapshot.
    @Override
    public void afterSingletonsInstantiated() {
        db.update("""
                update scans set status='FAILED', failure='INTERRUPTED', finished_at=current_timestamp
                where status in ('QUEUED','RUNNING')
                """);
    }

    Summary create(String project) {
        var id = UUID.randomUUID();
        db.update("insert into scans(id,project,status,created_at) values (?,?,'QUEUED',current_timestamp)",
                id, project);
        return get(id);
    }

    Summary get(UUID id) {
        return db.query(SUMMARY + " where id=?", ROW, id).stream().findFirst()
                .orElseThrow(() -> new ScanError(404, "SCAN_NOT_FOUND"));
    }

    List<Summary> history(int page, int size) {
        return db.query(SUMMARY + " order by created_at desc, id limit ? offset ?", ROW, size, (long) page * size);
    }

    JsonNode report(UUID id) {
        return db.query("select report from scans where id=?", rs -> {
            if (!rs.next()) throw new ScanError(404, "SCAN_NOT_FOUND");
            String body = rs.getString(1);
            if (body == null) throw new ScanError(409, "REPORT_UNAVAILABLE");
            return json.readTree(body);
        }, id);
    }

    DependencyChanges compare(String project, DependencyGraph graph) {
        return db.query("""
                select id, report from scans where project=? and status in ('COMPLETED','PARTIAL')
                order by finished_at desc, id limit 1
                """, rs -> {
            if (!rs.next()) return null;
            var prior = json.readTree(rs.getString(2)).get("dependencies");
            return DependencyChanges.compare(rs.getObject(1, UUID.class),
                    json.treeToValue(prior, DependencyGraph.class), graph);
        }, project);
    }

    boolean start(UUID id) {
        return db.update("update scans set status='RUNNING' where id=? and status='QUEUED'", id) == 1;
    }

    void finish(UUID id, ScanPipeline.Report report) {
        db.update("""
                update scans set status=?, report=?, finished_at=current_timestamp
                where id=? and status='RUNNING'
                """, report.partial() ? "PARTIAL" : "COMPLETED", json.writeValueAsString(report), id);
    }

    void fail(UUID id, String code) {
        db.update("""
                update scans set status='FAILED', failure=?, finished_at=current_timestamp
                where id=? and status in ('QUEUED','RUNNING')
                """, code, id);
    }
}
