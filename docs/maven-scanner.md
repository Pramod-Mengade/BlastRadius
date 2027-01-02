# Phase 1 Maven scanner

Use Java 21 and run `./mvnw test` from BlastRadius. The scanner tests create a temporary repository and require no live service. The Spring context smoke test uses H2. PostgreSQL integration remains untested.

## Calling the scanner

```java
Path root = Path.of("/scans/project");
Path pom = root.resolve("module/pom.xml");
var scanner = new PomScanner(Path.of("/scans/trusted-maven-cache"));
List<DependencyInfo> direct = scanner.scanDependencies(pom, root);
DependencyGraph graph = scanner.scanGraph(pom, root);
```

The no-argument constructor uses the current user's .m2/repository directory. Single-argument scan methods restrict local parents to the POM directory. Pass the checked-out project root explicitly for a parent above the module. Scan each module separately.

Maven Model Builder handles interpolation, inheritance, active profiles and imported dependency management. Direct results include inherited dependencies. Plugin dependencies and unused managed entries do not count. An invalid model or missing parent or BOM fails model construction.

Maven Resolver collects descriptors offline without running a lifecycle, loading project extensions or downloading JARs. Supply trusted POMs in Maven repository layout, including parents, BOMs and transitive descriptors. A build cache can lack descriptors for versions rejected during conflict resolution. A missing required descriptor fails graph collection. Never treat failed collection as an empty graph. Prepare the cache independently of project-controlled repository URLs. Avoid running Maven on an untrusted checkout to populate it.

The graph includes the project root and selected artifacts identified by group, artifact, version, extension and classifier. Multiple edges can point at the same conflict winner. Edge scope is the selected effective scope, not the original declaration. Direct test and provided dependencies are included. Filter for the intended classpath before interpreting results.

## Boundaries

- Use a read-only project snapshot and a separate trusted cache. Run hostile inputs in a resource-limited worker without secrets or network access. XML checks and offline resolution do not constitute process isolation.
- Root and local parent POMs are restricted to 8 MiB each and reject DOCTYPE. Maven Resolver reads transitive metadata from the trusted cache using its own parser.
- Target fixed release coordinates. Reactor resolution, timestamped snapshots, system paths, custom packaging extensions and settings-driven profiles are outside the supported scope. JDK activation follows the scanner JVM. A project's build environment can select a different graph.
- Dependency presence alone cannot establish method reachability. Reflection, dynamic dispatch, generated code and runtime class loading can obscure call paths. No vulnerability or safety conclusions are produced in Phase 1.
