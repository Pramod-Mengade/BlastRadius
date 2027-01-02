# Phase 4 — Method reachability

Use the Spring service `ReachabilityEngine` with a single Phase 3 graph, Phase 2 lookups for the same build, and a trusted mapping catalog.

```java
// reviewed is a Map<ReachabilityEngine.Key, ReachabilityEngine.Mapping>
var report = engine.analyze(graph, lookups, reviewed);
var findings = report.findings();
var incomplete = report.incompleteLookups();
```

## Evidence requirements

Each key contains the exact ecosystem, package name, resolved version and OSV advisory ID. Each mapping supplies a nonempty set of Phase 3 method signatures, a review reference and an exhaustive flag. Each method includes the qualified owner, name and ordered erased parameter types. Only set exhaustive when the evidence covers all affected methods for that release.

The reviewer must verify the source of the advisory-to-method association and the method's artifact ownership in the analyzed build. The graph lacks artifact provenance. It cannot disambiguate shaded, relocated or duplicate classes automatically. Omit uncertain mappings. A nonblank reference records provenance but cannot validate it. No production mappings are bundled. Passing an empty map leaves package-only findings UNKNOWN. No names are inferred from free text.

## Classification rules

| Result | Meaning |
| --- | --- |
| REACHABLE | An observed path leads from a recognized entry to a reviewed signature. The result includes the shortest observed method sequence and any known gaps. |
| UNREACHABLE_WITHIN_ANALYZED_GRAPH | No path exists in this graph, all mapped targets are represented, the mapping is exhaustive, the lookup completed and no known analysis gaps were reported. |
| UNKNOWN | Evidence is missing, graph structure is inconsistent, or a gap prevents a negative conclusion. |

A target may be a local declaration or an external call endpoint. An undeclared caller invalidates classification. A failed lookup without findings remains visible in incompleteLookups. Never use an empty findings list as a safety verdict.

## Traversal and limitations

CallPaths builds sorted adjacency lists and runs a single multi-source BFS. Predecessors reconstruct the shortest path by edge count across all entries and targets. An entry that matches a target has a one-method path. Equal distances use signature ordering. Iterative DFS is available via depthFirst for exploring the set reachable from one method. Both traversals handle cycles without recursion and take linear time in vertices and edges after sorting.

A path establishes static connectivity only. It cannot prove runtime execution, attacker control or exploitability. Phase 3 may miss reflection, runtime dispatch, dependency internals, generated code and framework callbacks. Even a graph with no diagnostics may omit behavior. Retain the graph scope, input revision, diagnostics and review reference with any downstream result.

Run `./mvnw test` with JDK 21. All Phase 4 mappings are synthetic test inputs. No scanned project build or network access is required by the engine.
