# Phase 8 — Incremental analysis and CI

## Repeat scans

Use the existing scan API. Version 2 reports add reusedSources, comparison and policy. The dashboard still reads version 1 reports. The baseline is the most recently finished COMPLETED or PARTIAL report for the same project name. Without a baseline, comparison is null. The dashboard links to the prior snapshot.

Each change identifies group, artifact, extension and optional classifier. A missing before value means addition, a missing after value means removal, and two versions indicate a change. This compares selected direct and transitive artifacts. It excludes the application root and does not detect scope-only or edge-only changes.

The service hashes relative Java paths and file contents with SHA-256. Identical inputs at the same source root reuse the immutable call graph. A changed compilation unit can alter resolution in other files, so any source edit invalidates the entire graph. The eight most recent source roots are cached in memory. Restart clears this cache. The database keeps report history. Use immutable input snapshots and the same project name across revisions.

Maven resolution runs on every request to account for inherited metadata. Phase 2 can reuse complete OSV lookups for one hour. Reachability, reviewed mappings, scoring and policy decisions are evaluated every time. The cache assumes the current source analyzer's empty external classpath. Include the classpath in the fingerprint before introducing configurable JAR inputs.

## Policy

| Spring property | GitHub Actions repository variable | Default |
| --- | --- | --- |
| blastradius.policy.fail-at-score | BLASTRADIUS_FAIL_AT_SCORE | 85 |
| blastradius.policy.fail-reachable | BLASTRADIUS_FAIL_REACHABLE | true |
| blastradius.policy.fail-partial | BLASTRADIUS_FAIL_PARTIAL | true |

The score threshold is inclusive and accepts 1 through 100. Each enabled rule independently blocks the gate. Partial coverage includes analysis diagnostics, incomplete lookups and method evidence gaps. A strict run can therefore fail even with zero findings. Policy results do not change scan completion status. A passing policy cannot establish safety.

## Run the Maven gate

Run from the trusted BlastRadius repository with JDK 21. Prepare a trusted Maven descriptor cache first. Running the following commands authorizes disclosure of the target project's Maven dependency names and versions to OSV.

```sh
./mvnw -B test
BLASTRADIUS_ALLOW_OSV=true ./mvnw -B -o -Dtest=PolicyGateIT -Dscan.project=/absolute/path/to/snapshot test
```

The target defaults to the current directory. Use only approved snapshots in this process. Maven runs the scanner's tests, never a target build. Maven offline mode still allows the OSV HTTP client to contact OSV. Set Spring properties via -D, for example -Dblastradius.policy.fail-at-score=75. The integration test uses an isolated H2 database. A completed assessment writes target/blastradius-report.json before asserting the decision. Policy violations and operational failures produce nonzero exit codes. Use a fresh workspace for CI and never rely on a previous report after a failed run. The standalone gate starts cold and has no cross-run comparison baseline.

## GitHub Actions

The workflow in .github/workflows/blastradius.yml is limited to main with read-only repository permissions. It checks this repository's trusted checkout. Dispatch it on main with allow_osv checked or set BLASTRADIUS_ALLOW_OSV to true as a repository variable for pushes to main. Without opt-in the job is skipped. No workflow runs on pull requests. Keep main protected. Reports remain on the runner and are not uploaded.

A fresh runner can lack Maven descriptors even after the trusted build, especially for versions discarded by conflict resolution. Missing metadata fails the job. Only use independently trusted caches. Review analysis diagnostics before setting a required check. The default policy rejects partial coverage and the current analyzer cannot resolve every project symbol.
