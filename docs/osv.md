# Phase 2 — OSV advisory lookup

Inject the Spring service `VulnerabilityScanner` and pass the dependency graph from Phase 1.

```java
var graph = pomScanner.scanGraph(pom, projectRoot);
var results = vulnerabilityScanner.scan(graph);
boolean complete = results.stream()
        .allMatch(r -> r.status() == AdvisorySource.Status.COMPLETE);
```

Only call this service for projects whose dependency coordinates may be sent to OSV. It submits Maven group ID, artifact ID and version to https://api.osv.dev/v1/query over HTTPS. This can disclose internal package names. Source files, project paths and credentials are excluded. No network call occurs during application startup or Phase 1 scanning.

The scanner queries each selected dependency version once per scan, including test and provided scopes. The application root is excluded. Classifier variants share an OSV lookup. No scanned build or plugin runs.

## Interpreting results

- COMPLETE means OSV answered all pages for the exact package and version. An empty list means no matching advisory was returned at the displayed time. It cannot establish safety.
- RATE_LIMITED, UNAVAILABLE, INVALID_RESPONSE, INTERRUPTED and UNSUPPORTED indicate incomplete coverage. Keep partial findings and retry failed coordinates later. No automatic retries run.
- Each advisory retains its OSV ID, CVE identifiers, source severity label, available score strings or CVSS vectors, HTTPS references and reported Maven fix events. Withdrawn records are skipped. Missing labels remain UNKNOWN. OSV IDs remain distinct even if they share a CVE.
- A fix may belong to another maintenance branch. Check the advisory, verify compatibility and rescan the chosen upgrade. No method reachability or risk score is inferred.

Requests are sequential with a five-second connection timeout, fifteen-second request timeout and a 100-page limit per coordinate. A repeated page token fails the lookup. Completed lookups including empty results use a process-local cache with a one-hour lifetime and a 1,024-entry limit. Restarting the application clears it.

Run `./mvnw test` with JDK 21. OSV tests use a loopback HTTP server and synthetic test-only responses. The live API is unnecessary for the test suite.
