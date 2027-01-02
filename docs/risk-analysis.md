# Phase 5 — Remediation priority

Inject the Spring service `RiskAnalyzer`. Use one build's Phase 3 graph, Phase 2 lookups and Phase 4 reviewed mappings. The service runs the reachability engine once and joins advisory metadata by ecosystem, package, exact version and OSV ID. Duplicate identities are rejected to prevent ambiguous scoring.

```java
var assessment = riskAnalyzer.analyze(graph, lookups, reviewedMappings);
var priorities = assessment.ranked();
var coverageGaps = assessment.incompleteLookups();
var diagnostics = assessment.diagnostics();
```

## Default scoring policy

Add the severity points and reachability points. The maximum is 100. This ordinal score helps schedule remediation. It does not measure exploit probability or calculate a CVSS base score.

| Advisory label | Severity points |
| --- | ---: |
| Critical | 70 |
| High | 55 |
| Medium or moderate | 35 |
| Low | 15 |
| Missing or unrecognized | 35 |

The severity label is case insensitive. OSV labels that are absent arrive as UNKNOWN. A provisional midpoint keeps these findings in review while preserving the original label and score strings. Raw CVSS vectors are retained for review.

| Phase 4 classification | Reachability points |
| --- | ---: |
| REACHABLE | 30 |
| UNKNOWN | 15 |
| UNREACHABLE_WITHIN_ANALYZED_GRAPH | 0 |

The full reachability bonus can move a high severity finding above a critical one with no observed path. Uncertainty retains half that bonus. A reachable high and an unknown critical each score 85. The observed path takes precedence on ties. Remaining ties sort by ecosystem, name, version and advisory ID.

Each result includes both point contributions, the advisory, the Phase 4 finding with path and gaps, and recommended next steps. Reported fixes are listed alphabetically for reproducibility. They may apply to different release lines. Review vendor guidance, check all advisories for the selected release, verify the resolved dependency tree and retest before deployment.

## Coverage

An empty ranked list cannot establish safety. Always review incomplete lookups, including failures with no findings, and graph diagnostics. Runtime dispatch and reflection can hide paths. A static path alone cannot establish exploitability. This phase performs no automatic upgrades, external requests or build-policy decisions.

Run `./mvnw test` with JDK 21. Risk tests use synthetic advisories and the real reachability service.
