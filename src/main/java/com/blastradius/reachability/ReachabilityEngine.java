package com.blastradius.reachability;

import com.blastradius.analysis.CallGraph;
import com.blastradius.analysis.CallGraph.Method;
import com.blastradius.vulnerability.AdvisorySource.Lookup;
import com.blastradius.vulnerability.AdvisorySource.PackageVersion;
import com.blastradius.vulnerability.AdvisorySource.Status;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class ReachabilityEngine {
    public enum Classification { REACHABLE, UNREACHABLE_WITHIN_ANALYZED_GRAPH, UNKNOWN }

    public enum Gap {
        INCOMPLETE_LOOKUP, MISSING_MAPPING, PARTIAL_MAPPING, TARGET_OUTSIDE_GRAPH,
        NO_ENTRY_POINTS, GRAPH_DIAGNOSTICS, UNDECLARED_CALLER
    }

    public record Key(PackageVersion target, String advisoryId) {}

    /** Supplied by a trusted reviewer for this exact advisory and package version. */
    public record Mapping(Set<Method> methods, String evidence, boolean exhaustive) {
        public Mapping {
            methods = Set.copyOf(methods);
            if (methods.isEmpty() || evidence == null || evidence.isBlank()) {
                throw new IllegalArgumentException("Method signatures and review evidence are required");
            }
        }
    }

    public record Finding(Key key, Classification classification, List<Method> shortestPath,
                          Set<Gap> gaps, String evidence) {
        public Finding {
            shortestPath = List.copyOf(shortestPath);
            gaps = Set.copyOf(gaps);
        }
    }

    /** Retain even failed lookups with no advisory IDs so coverage gaps survive reporting. */
    public record Report(List<Finding> findings, List<Lookup> incompleteLookups, List<String> diagnostics) {
        public Report {
            findings = List.copyOf(findings);
            incompleteLookups = List.copyOf(incompleteLookups);
            diagnostics = List.copyOf(diagnostics);
        }
    }

    public Report analyze(CallGraph graph, List<Lookup> lookups, Map<Key, Mapping> reviewed) {
        var paths = new CallPaths(graph);
        var common = EnumSet.noneOf(Gap.class);
        if (!graph.diagnostics().isEmpty()) common.add(Gap.GRAPH_DIAGNOSTICS);
        if (graph.entryPoints().isEmpty()) common.add(Gap.NO_ENTRY_POINTS);
        if (!graph.methods().containsAll(graph.entryPoints())
                || graph.calls().stream().anyMatch(c -> !graph.methods().contains(c.caller()))) {
            common.add(Gap.UNDECLARED_CALLER);
        }

        var incomplete = new ArrayList<Lookup>();
        var findings = new ArrayList<Finding>();
        for (var lookup : lookups) {
            var gaps = common.clone();
            if (lookup.status() != Status.COMPLETE) {
                incomplete.add(lookup);
                gaps.add(Gap.INCOMPLETE_LOOKUP);
            }
            for (var advisory : lookup.findings()) {
                var key = new Key(lookup.target(), advisory.id());
                findings.add(classify(paths, key, reviewed.get(key), gaps.clone()));
            }
        }
        return new Report(findings, incomplete, graph.diagnostics());
    }

    private Finding classify(CallPaths paths, Key key, Mapping mapping, EnumSet<Gap> gaps) {
        if (mapping == null) {
            gaps.add(Gap.MISSING_MAPPING);
            return new Finding(key, Classification.UNKNOWN, List.of(), gaps, "");
        }
        if (!mapping.exhaustive()) gaps.add(Gap.PARTIAL_MAPPING);
        if (!mapping.methods().stream().allMatch(paths::contains)) gaps.add(Gap.TARGET_OUTSIDE_GRAPH);
        var path = paths.shortestPath(mapping.methods());
        Classification result;
        if (gaps.contains(Gap.UNDECLARED_CALLER)) result = Classification.UNKNOWN;
        else if (!path.isEmpty()) result = Classification.REACHABLE;
        else if (gaps.isEmpty()) result = Classification.UNREACHABLE_WITHIN_ANALYZED_GRAPH;
        else result = Classification.UNKNOWN;
        return new Finding(key, result, path, gaps, mapping.evidence());
    }
}
