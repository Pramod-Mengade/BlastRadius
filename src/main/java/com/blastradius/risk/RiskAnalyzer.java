package com.blastradius.risk;

import com.blastradius.analysis.CallGraph;
import com.blastradius.reachability.ReachabilityEngine;
import com.blastradius.reachability.ReachabilityEngine.*;
import com.blastradius.vulnerability.AdvisorySource.Advisory;
import com.blastradius.vulnerability.AdvisorySource.Lookup;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class RiskAnalyzer {
    private final ReachabilityEngine engine;

    public RiskAnalyzer(ReachabilityEngine engine) {
        this.engine = engine;
    }

    public record Risk(Advisory advisory, Finding finding, int severityPoints,
                       int reachabilityPoints, int score, List<String> recommendations) {
        public Risk {
            recommendations = List.copyOf(recommendations);
            if (score != severityPoints + reachabilityPoints) throw new IllegalArgumentException("Invalid score");
        }
    }

    public record Assessment(List<Risk> ranked, List<Lookup> incompleteLookups, List<String> diagnostics) {
        public Assessment {
            ranked = List.copyOf(ranked);
            incompleteLookups = List.copyOf(incompleteLookups);
            diagnostics = List.copyOf(diagnostics);
        }
    }

    private static final Comparator<Risk> PRIORITY = Comparator.comparingInt(Risk::score).reversed()
            .thenComparing(r -> r.finding().classification() != Classification.REACHABLE)
            .thenComparing(r -> r.finding().key().target().ecosystem())
            .thenComparing(r -> r.finding().key().target().name())
            .thenComparing(r -> r.finding().key().target().version())
            .thenComparing(r -> r.advisory().id());

    public Assessment analyze(CallGraph graph, List<Lookup> lookups, Map<Key, Mapping> reviewed) {
        var advisories = new HashMap<Key, Advisory>();
        for (var lookup : lookups) {
            for (var advisory : lookup.findings()) {
                var key = new Key(lookup.target(), advisory.id());
                if (advisories.putIfAbsent(key, advisory) != null) {
                    throw new IllegalArgumentException("Duplicate advisory for the same package version");
                }
            }
        }
        var report = engine.analyze(graph, lookups, reviewed);
        var risks = report.findings().stream()
                .map(f -> assess(advisories.get(f.key()), f))
                .sorted(PRIORITY).toList();
        return new Assessment(risks, report.incompleteLookups(), report.diagnostics());
    }

    private Risk assess(Advisory advisory, Finding finding) {
        var actions = new ArrayList<String>();
        int severity = switch (advisory.severity().strip().toUpperCase(Locale.ROOT)) {
            case "CRITICAL" -> 70;
            case "HIGH" -> 55;
            case "MODERATE", "MEDIUM" -> 35;
            case "LOW" -> 15;
            default -> {
                actions.add("Verify the missing or unrecognized severity with the advisory publisher.");
                yield 35;
            }
        };
        int reachability = switch (finding.classification()) {
            case REACHABLE -> {
                actions.add("Review the observed call path and prioritize remediation of the affected dependency.");
                yield 30;
            }
            case UNKNOWN -> {
                actions.add("Resolve the reported evidence gaps before ruling out exposure.");
                yield 15;
            }
            case UNREACHABLE_WITHIN_ANALYZED_GRAPH -> {
                actions.add("Review runtime dispatch and unmodeled entry points before deferring an update.");
                yield 0;
            }
        };
        if (finding.gaps().contains(Gap.INCOMPLETE_LOOKUP)) actions.add("Retry the incomplete OSV lookup.");
        if (finding.gaps().contains(Gap.MISSING_MAPPING) || finding.gaps().contains(Gap.PARTIAL_MAPPING)) {
            actions.add("Obtain reviewed affected method signatures for this exact release.");
        }
        if (advisory.reportedFixes().isEmpty()) {
            actions.add("Check the vendor advisory for mitigations or a supported replacement. No fix was reported.");
        } else {
            actions.add("Check branch compatibility and other advisories before upgrading. Reported fixes include "
                    + String.join(", ", new TreeSet<>(advisory.reportedFixes())) + ".");
        }
        actions.add("Verify the resolved Maven version, run regression tests and rescan after remediation.");
        return new Risk(advisory, finding, severity, reachability, severity + reachability, actions);
    }
}
