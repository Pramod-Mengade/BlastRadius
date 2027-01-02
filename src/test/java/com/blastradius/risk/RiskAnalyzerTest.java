package com.blastradius.risk;

import com.blastradius.analysis.CallGraph;
import com.blastradius.analysis.CallGraph.Method;
import com.blastradius.reachability.ReachabilityEngine;
import com.blastradius.reachability.ReachabilityEngine.*;
import com.blastradius.vulnerability.AdvisorySource.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RiskAnalyzerTest {
    private final RiskAnalyzer analyzer = new RiskAnalyzer(new ReachabilityEngine());
    private final Method entry = new Method("Fixture", "main", List.of());
    private final Method isolated = new Method("Fixture", "other", List.of());
    private final CallGraph graph = new CallGraph(Set.of("Fixture"), Set.of(entry, isolated),
            Set.of(entry), List.of(), List.of());
    private final PackageVersion pkg = new PackageVersion("Maven", "fixture:lib", "1");

    private Advisory advisory(String id, String severity, String... fixes) {
        return new Advisory(id, "", Set.of(), severity, Set.of(), Set.of(fixes), Set.of());
    }

    private Lookup lookup(Advisory... items) {
        return new Lookup(pkg, Instant.EPOCH, Status.COMPLETE, List.of(items));
    }

    private Mapping mapping(Method method) {
        return new Mapping(Set.of(method), "fixture review", true);
    }

    @Test
    void prioritizesReachabilityAndExplainsEachScore() {
        var data = lookup(advisory("A", "HIGH"), advisory("B", "high"), advisory("C", "HIGH"));
        var ranked = analyzer.analyze(graph, List.of(data), Map.of(
                new Key(pkg, "A"), mapping(isolated), new Key(pkg, "C"), mapping(entry))).ranked();
        assertEquals(List.of("C", "B", "A"), ranked.stream().map(r -> r.advisory().id()).toList());
        assertEquals(List.of(85, 70, 55), ranked.stream().map(RiskAnalyzer.Risk::score).toList());
        assertEquals(55, ranked.getFirst().severityPoints());
        assertEquals(30, ranked.getFirst().reachabilityPoints());
        assertEquals(List.of(entry), ranked.getFirst().finding().shortestPath());
    }

    @Test
    void breaksTiesByReachabilityThenId() {
        var data = lookup(advisory("B", "critical"), advisory("A", "critical"), advisory("Z", "high"));
        var ranked = analyzer.analyze(graph, List.of(data), Map.of(new Key(pkg, "Z"), mapping(entry))).ranked();
        assertEquals(List.of("Z", "A", "B"), ranked.stream().map(r -> r.advisory().id()).toList());
    }

    @Test
    void preservesUnknownSeverityAndDoesNotInventFixes() {
        var result = analyzer.analyze(graph, List.of(lookup(advisory("A", "UNKNOWN"))), Map.of());
        var risk = result.ranked().getFirst();
        assertEquals(50, risk.score());
        assertEquals("UNKNOWN", risk.advisory().severity());
        assertEquals(Classification.UNKNOWN, risk.finding().classification());
        assertTrue(risk.recommendations().stream().anyMatch(s -> s.contains("No fix")));
        assertTrue(risk.recommendations().stream().anyMatch(s -> s.contains("severity")));
    }

    @Test
    void keepsPartialCoverageSeparateAndListsReportedBranches() {
        var partial = new Lookup(pkg, Instant.EPOCH, Status.RATE_LIMITED,
                List.of(advisory("A", "MODERATE", "2.1", "1.4")));
        var failed = new Lookup(new PackageVersion("Maven", "fixture:other", "1"),
                Instant.EPOCH, Status.UNAVAILABLE, List.of());
        var result = analyzer.analyze(graph, List.of(partial, failed), Map.of(new Key(pkg, "A"), mapping(isolated)));
        assertEquals(List.of(partial, failed), result.incompleteLookups());
        assertEquals(1, result.ranked().size());
        var risk = result.ranked().getFirst();
        assertEquals(Classification.UNKNOWN, risk.finding().classification());
        assertTrue(risk.recommendations().stream().anyMatch(s -> s.contains("1.4, 2.1")));
        assertTrue(risk.recommendations().stream().anyMatch(s -> s.contains("Retry")));
    }

    @Test
    void matchesSeverityByExactVersionAndRejectsDuplicates() {
        var other = new PackageVersion("Maven", pkg.name(), "2");
        var first = lookup(advisory("A", "LOW"));
        var second = new Lookup(other, Instant.EPOCH, Status.COMPLETE, List.of(advisory("A", "CRITICAL")));
        var ranked = analyzer.analyze(graph, List.of(first, second), Map.of(new Key(other, "A"), mapping(entry))).ranked();
        assertEquals(List.of(100, 30), ranked.stream().map(RiskAnalyzer.Risk::score).toList());
        assertEquals(other, ranked.getFirst().finding().key().target());
        assertThrows(IllegalArgumentException.class, () -> analyzer.analyze(graph, List.of(first, first), Map.of()));
    }
}
