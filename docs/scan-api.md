# Phase 6 — Scan API

Run a single BlastRadius instance per dedicated PostgreSQL database. The service binds to loopback by default. There is no authentication or tenant isolation. Keep it private. Restrict access to trusted operators and protect the database and its backups.

## Setup

1. Create the PostgreSQL database blastradius. Supply DB_PASSWORD through the runtime secret store. Override SPRING_DATASOURCE_URL, SPRING_DATASOURCE_USERNAME and SPRING_DATASOURCE_PASSWORD when needed. The account needs permission to create the scans table and index on startup.
2. Set BLASTRADIUS_PROJECTS_ROOT to an absolute directory containing approved, immutable project snapshots. For project demo the service expects demo/pom.xml and demo/src/main/java under that directory. Use a separate trusted Maven cache in the service account's .m2/repository. Never put secrets, the cache or unrelated projects under the scan root. An unset root disables submission.
3. Start BlastRadius with JDK 21 and `./mvnw spring-boot:run` in this repository. The service reads project files without invoking their builds. This in-process worker is intended for trusted snapshots. Hostile inputs require an isolated resource-limited worker.

## Requests

| Method | Path | Success |
| --- | --- | --- |
| POST | /api/v1/scans | 202 with queued summary and Location header |
| GET | /api/v1/scans?page=0&size=20 | 200 with newest summaries first, size 1–100 |
| GET | /api/v1/scans/{id} | 200 with project, UUID, status, timestamps and failure code |
| GET | /api/v1/scans/{id}/report | 200 with a stored JSON snapshot |
| GET | /api/v1/health | Existing service health response |

Submitting a scan with allowOsv set to true authorizes sending dependency names and versions to OSV. Only submit projects where this is permitted.

```sh
curl -i http://127.0.0.1:8080/api/v1/scans \
  -H 'Content-Type: application/json' \
  -d '{"project":"demo","allowOsv":true}'
```

Poll the returned Location until a terminal status appears. Append /report to that URL for COMPLETED or PARTIAL. Project names start with an ASCII letter or digit and allow letters, digits, underscores, periods and hyphens up to 100 characters. Paths and project directory symlinks are rejected.

Invalid requests return 400. Missing projects or scans return 404. A report that is pending or failed returns 409. Missing configuration, a saturated queue or unavailable storage can return 503. Domain errors carry a machine-readable code in a problem detail response.

## Reports and status

A single worker accepts up to 16 waiting jobs. QUEUED transitions to RUNNING. Terminal outcomes are COMPLETED, PARTIAL and FAILED. Restarting marks unfinished jobs FAILED with INTERRUPTED. Do not share this database across concurrent instances. Database outages can leave stale rows until restart.

Each report stores schemaVersion, scanId, project, dependencies (nodes, edges and root), lookups, assessment and partial. The assessment contains ranked findings with severity, risk components, recommendations, coverage gaps, mapping evidence and shortestPath when observed. Failures with no advisory IDs remain in incompleteLookups. Report JSON is stored as a text snapshot in the same atomic update as terminal status. History queries omit the report column. There is no automatic retention policy.

This API analyzes a single Maven module's Java source with project and JDK symbols. It does not automatically add third-party JARs or compiled output. A missing source tree, unresolved analysis, incomplete lookup or finding gap makes the report PARTIAL. Missing required Maven metadata fails the scan. Provide a trusted ScanPipeline.ReviewedMappings bean for reviewed mappings per immutable project name. The default catalog is empty. An OSV finding alone therefore has UNKNOWN reachability. Even COMPLETED cannot certify safety.

## Verification

Run `./mvnw test` for H2 tests. Set SCAN_TEST_URL to a JDBC URL for a disposable PostgreSQL database and supply SCAN_TEST_USER and SCAN_TEST_PASSWORD to exercise ScanApiTest on PostgreSQL. These tests create rows and simulate restart recovery. Never point them at an active database. Only OSV responses and reviewed mappings use synthetic fixtures.
