# BlastRadius

BlastRadius helps Java teams review known dependency advisories. It resolves a Maven graph, checks selected package versions against OSV, builds a static Java call graph and ranks findings with their supporting evidence. The React dashboard shows scan history, dependency changes, policy outcomes and downloadable JSON reports.

**Deployment scope** — A private, single-operator service for approved, immutable source snapshots. The API has no authentication or tenant isolation. Keep it on loopback or behind an authenticated gateway. Do not accept arbitrary uploads or run untrusted builds.

## Run the demo with Docker Compose

Use Linux or WSL with JDK 21, Node 24 with npm, Docker Engine with Compose v2, curl, GNU coreutils, OpenSSL and Python 3. Run from the repository root. Maven is supplied by the wrapper. The first build needs network access to Maven Central, npm and the container registry.

```sh
# Only needed if the archive extractor removed executable bits
chmod +x mvnw scripts/*.sh

# Build React, run Java tests, package the executable JAR and prepare POM metadata
./scripts/package.sh

# Create a local database secret once. Keep the same secret for the persistent volume.
test -e .env || (umask 077 && printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 32)" > .env)
docker compose up -d --build --wait
python3 scripts/smoke.py
```

Open [the dashboard](http://127.0.0.1:8090). Select **New scan**, enter **jdbc-demo**, approve sharing dependency names and versions with OSV, and start the scan. The dashboard polls until a terminal status is recorded. Open a finding to see the score, evidence gaps and remediation guidance. Use **Dependency graph** to move between the project, PostgreSQL JDBC and Checker Qual. Run a second scan to see the baseline and graph reuse.

To run the same public fixture check from a terminal, explicitly authorize the OSV lookup.

```sh
python3 scripts/smoke.py --allow-osv
docker compose ps
```

The [fixture](demo/projects/jdbc-demo/pom.xml) references org.postgresql:postgresql 42.7.4, a release listed in [GHSA-hq9p-pm7w-8p54](https://osv.dev/vulnerability/GHSA-hq9p-pm7w-8p54). The preparation script verifies SHA-256 hashes of two public POMs. It downloads no fixture JARs. Never build or deploy this deliberately outdated example. Its Java entry point only prints a message. The scanner reads it as source.

Expect two dependency lookups. Advisory counts change as OSV updates. Package evidence alone yields UNKNOWN reachability. With no reviewed mappings the demo should show PARTIAL and fail the default policy. Expand the coverage panel to distinguish missing mappings from connectivity failures. The live smoke check requires successful OSV responses.

### Using a prebuilt release

A release bundle containing target/blastradius.jar and target/demo-repository can skip the package script. Run the secret creation, Compose and smoke commands from that bundle. The JAR contains the React build. The Dockerfile packages these existing artifacts and runs as UID 10001 with a read-only filesystem and a temporary writable /tmp. Only the application port is published, on loopback. The PostgreSQL data volume survives `docker compose down`.

## How a scan works

```mermaid
flowchart LR
    User[React dashboard] --> API[Spring Boot REST API]
    API --> Queue[Bounded worker queue]
    Queue --> Pipeline[Scan pipeline]
    Pipeline --> Maven[Offline Maven resolver]
    Pipeline --> Java[JavaParser source analysis]
    Maven --> OSV[OSV query and cache]
    Java --> Graph[Method call graph]
    ASM[Optional ASM bytecode analysis] --> Graph
    OSV --> Engine[Reachability engine]
    Graph --> Engine
    Reviews[Reviewed method mappings] --> Engine
    Engine --> Risk[Risk scoring and policy]
    Risk --> Store[(PostgreSQL snapshots)]
    API --> Store
```

```mermaid
stateDiagram-v2
    [*] --> QUEUED
    QUEUED --> RUNNING
    QUEUED --> FAILED: Queue full or interrupted
    RUNNING --> COMPLETED: No reported gaps
    RUNNING --> PARTIAL: Coverage gaps
    RUNNING --> FAILED: Error or interruption
```

- The API accepts a project directory name and explicit OSV consent. It never invokes Maven or Java on a scanned checkout. The Maven wrapper builds BlastRadius itself.
- Source analysis caches eight graphs by source path and content. The worker resolves dependencies on every scan. Complete advisory queries are cached in memory for one hour. A restart clears both caches.
- Reports retain the selected graph, advisories, method paths, score components, recommendations, policy decision and changes against the previous finished scan. Historical results are stored as JSON text in the scans table.
- Policy thresholds govern CI independently of processing status. The defaults reject risk scores of 85 or higher, reachable findings or partial analysis. Scores are local prioritization weights, not CVSS probabilities.

## Configure your own project

Prepare a read-only directory with one approved snapshot per immediate child. Use the same child name across revisions for comparisons. Each project needs pom.xml and src/main/java. Prepare a separate Maven-layout descriptor cache containing parent POMs, imported BOMs, direct and transitive POMs. Do not mount settings.xml, credentials or a developer home directory. Missing required metadata fails the scan.

For Compose, add these mounts to the app service in a local compose.override.yaml. Give UID 10001 read and directory traversal permissions. The mounts replace the demo inputs.

```yaml
services:
  app:
    volumes:
      - /srv/blastradius/projects:/projects:ro
      - /srv/blastradius/descriptors:/app/.m2/repository:ro
```

For local Java development, create a PostgreSQL database named blastradius and supply DB_PASSWORD through your shell's secret manager. Set BLASTRADIUS_PROJECTS_ROOT to the absolute snapshot directory. Spring reads the local user's .m2/repository. The packaged app can use the fixture cache as follows with an existing local database.

```sh
mkdir -p target/demo-home/.m2
cp -R target/demo-repository/. target/demo-home/.m2/repository/
export BLASTRADIUS_PROJECTS_ROOT="$PWD/demo/projects"
java -Duser.home="$PWD/target/demo-home" -jar target/blastradius.jar
```

The native service defaults to 127.0.0.1 port 8080. For React development run `npm --prefix frontend run dev` after installing dependencies. The dev server uses port 5173 and proxies /api to 8080.

| Setting | Purpose |
| --- | --- |
| DB_PASSWORD | Required database credential. Keep .env private and outside source control. |
| BLASTRADIUS_PORT | Host port for Compose, default 8090. Pass the same port to smoke.py with --port. |
| SPRING_DATASOURCE_URL / SPRING_DATASOURCE_USERNAME | Override JDBC location and database role for native deployment. |
| BLASTRADIUS_PROJECTS_ROOT | Approved parent directory. Submissions are disabled when unset. |
| BLASTRADIUS_POLICY_FAILATSCORE | Inclusive risk threshold from 1 to 100. |
| BLASTRADIUS_POLICY_FAILREACHABLE / BLASTRADIUS_POLICY_FAILPARTIAL | Independent policy switches, both default true. |

## API and tests

See the [OpenAPI 3.1 contract](docs/openapi.yaml) and [HTTP examples](docs/scan-api.md). The following requests read existing data without triggering OSV queries.

```sh
curl -fsS http://127.0.0.1:8090/api/v1/health
curl -fsS 'http://127.0.0.1:8090/api/v1/scans?size=10'
```

| Command | Coverage |
| --- | --- |
| ./mvnw test | Backend tests with H2 and controlled OSV responses |
| ./scripts/package.sh | Clean Java verification plus the production dashboard bundle and demo descriptors |
| cd frontend && npx playwright install chromium && npm test | Browser tests with desktop and mobile viewports |
| node frontend/release-check.mjs | Live download and dependency navigation after the demo is in recent history |
| python3 scripts/smoke.py | Local dashboard, API and database checks |
| python3 scripts/smoke.py --allow-osv | End-to-end demo with real OSV responses |

For PostgreSQL integration tests set SCAN_TEST_URL, SCAN_TEST_USER and SCAN_TEST_PASSWORD to a **disposable** database before running Maven. Tests write rows and simulate restart recovery. Browser tests support CHROMIUM_PATH. CI on main requires explicit opt-in to disclose package coordinates. See [CI policy and failure behavior](docs/incremental-ci.md).

## Limits and operational checklist

1. Run a single instance per database. One worker processes up to 16 queued requests. Startup marks unfinished scans as interrupted. Keep approved snapshots immutable and isolate hostile inputs in a separate constrained worker before expanding access.
2. The health endpoint verifies liveness. Compose also checks a database-backed history request. Use `docker compose logs --tail=100 app` to investigate startup failures. Keep logs and exported reports private. Configure outbound HTTPS to api.osv.dev and provide trusted CA certificates and Java proxy properties when necessary. Never disable TLS verification.
3. Use a secret manager, authentication, TLS, rate limits and a dedicated least-privilege database role before shared deployment. Compose uses the PostgreSQL bootstrap account for convenience. Replace startup schema initialization with managed migrations before schema changes. Back up PostgreSQL, test restores and define retention. Deleting the Compose volume destroys history.
4. Source analysis covers a single Maven module with JDK and project symbols. Runtime dispatch, reflection, proxies, generated code, external library internals and missing classpaths can hide paths. The optional ASM API reads existing classes separately. A reviewed mapping must match the artifact, version and method. No production mapping catalog is bundled.
5. REACHABLE means a static path exists. UNREACHABLE_WITHIN_ANALYZED_GRAPH applies only to the observed graph. UNKNOWN means the evidence is insufficient. None of these classifications proves exploitability or safety. Never treat an empty partial report as clearance.

## Engineering references

[Dependency resolution](docs/maven-scanner.md) · [OSV](docs/osv.md) · [Java analysis](docs/java-analysis.md) · [Reachability](docs/reachability.md) · [Scoring](docs/risk-analysis.md) · [REST and persistence](docs/scan-api.md) · [Dashboard](docs/dashboard.md) · [Incremental scanning and CI](docs/incremental-ci.md)
