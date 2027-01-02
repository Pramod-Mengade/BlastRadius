package com.blastradius.scan;

import com.blastradius.model.DependencyGraph;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class ScanStore implements SmartInitializingSingleton {

    public enum Status {
        QUEUED,
        RUNNING,
        COMPLETED,
        PARTIAL,
        FAILED
    }

    public record Summary(
            UUID id,
            String project,
            Status status,
            Instant createdAt,
            Instant finishedAt,
            String failure
    ) {}

    private static final String SUMMARY =
            "SELECT id, project, status, created_at, " +
                    "finished_at, failure FROM scans";

    private static final RowMapper<Summary> ROW = (rs, n) -> {

        var end = rs.getTimestamp("finished_at");

        return new Summary(
                UUID.fromString(rs.getString("id")),
                rs.getString("project"),
                Status.valueOf(rs.getString("status")),
                rs.getTimestamp("created_at").toInstant(),
                end == null ? null : end.toInstant(),
                rs.getString("failure")
        );
    };

    private final JdbcTemplate db;
    private final ObjectMapper json;

    public ScanStore(
            JdbcTemplate db,
            ObjectMapper json
    ) {
        this.db = db;
        this.json = json;
    }

    // Mark interrupted scans as failed after application restart.
    @Override
    public void afterSingletonsInstantiated() {

        db.update("""
                UPDATE scans
                SET status = 'FAILED',
                    failure = 'INTERRUPTED',
                    finished_at = CURRENT_TIMESTAMP(6)
                WHERE status IN ('QUEUED', 'RUNNING')
                """);
    }

    // Create a new scan.
    Summary create(String project) {

        UUID id = UUID.randomUUID();

        db.update("""
                INSERT INTO scans (
                    id,
                    project,
                    status,
                    created_at
                )
                VALUES (?, ?, 'QUEUED', CURRENT_TIMESTAMP(6))
                """,
                id.toString(),
                project
        );

        return get(id);
    }

    // Retrieve scan details.
    Summary get(UUID id) {

        return db.query(
                        SUMMARY + " WHERE id = ?",
                        ROW,
                        id.toString()
                )
                .stream()
                .findFirst()
                .orElseThrow(() ->
                        new ScanError(404, "SCAN_NOT_FOUND")
                );
    }

    // Retrieve paginated scan history.
    List<Summary> history(int page, int size) {

        return db.query(
                SUMMARY +
                        " ORDER BY created_at DESC, id LIMIT ? OFFSET ?",
                ROW,
                size,
                (long) page * size
        );
    }

    // Retrieve the stored JSON report.
    JsonNode report(UUID id) {

        return db.query(
                "SELECT report FROM scans WHERE id = ?",
                rs -> {

                    if (!rs.next()) {
                        throw new ScanError(
                                404,
                                "SCAN_NOT_FOUND"
                        );
                    }

                    String body = rs.getString("report");

                    if (body == null) {
                        throw new ScanError(
                                409,
                                "REPORT_UNAVAILABLE"
                        );
                    }

                    return json.readTree(body);
                },
                id.toString()
        );
    }

    // Compare dependencies with the previous scan.
    DependencyChanges compare(
            String project,
            DependencyGraph graph
    ) {

        return db.query("""
                SELECT id, report
                FROM scans
                WHERE project = ?
                AND CAST(project AS BINARY) = CAST(? AS BINARY)
                AND status IN ('COMPLETED', 'PARTIAL')
                ORDER BY finished_at DESC, id
                LIMIT 1
                """,
                rs -> {

                    if (!rs.next()) {
                        return null;
                    }

                    UUID previousId = UUID.fromString(
                            rs.getString("id")
                    );

                    JsonNode prior = json
                            .readTree(rs.getString("report"))
                            .get("dependencies");

                    return DependencyChanges.compare(
                            previousId,
                            json.treeToValue(
                                    prior,
                                    DependencyGraph.class
                            ),
                            graph
                    );
                },
                project,
                project
        );
    }

    // Start a queued scan.
    boolean start(UUID id) {

        return db.update("""
                UPDATE scans
                SET status = 'RUNNING'
                WHERE id = ?
                AND status = 'QUEUED'
                """,
                id.toString()
        ) == 1;
    }

    // Complete a scan and store its JSON report.
    void finish(UUID id, ScanPipeline.Report report) {

        db.update("""
                UPDATE scans
                SET status = ?,
                    report = ?,
                    finished_at = CURRENT_TIMESTAMP(6)
                WHERE id = ?
                AND status = 'RUNNING'
                """,
                report.partial() ? "PARTIAL" : "COMPLETED",
                json.writeValueAsString(report),
                id.toString()
        );
    }

    // Mark a scan as failed.
    void fail(UUID id, String code) {

        db.update("""
                UPDATE scans
                SET status = 'FAILED',
                    failure = ?,
                    finished_at = CURRENT_TIMESTAMP(6)
                WHERE id = ?
                AND status IN ('QUEUED', 'RUNNING')
                """,
                code,
                id.toString()
        );
    }
}