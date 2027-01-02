package com.blastradius.reachability;

import com.blastradius.analysis.CallGraph;
import com.blastradius.analysis.CallGraph.Call;
import com.blastradius.analysis.CallGraph.Method;
import com.blastradius.analysis.JavaAnalyzer;
import com.blastradius.reachability.ReachabilityEngine.*;
import com.blastradius.vulnerability.AdvisorySource.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import static com.blastradius.reachability.ReachabilityEngine.Classification.*;
import static org.junit.jupiter.api.Assertions.*;

class ReachabilityEngineTest {
    private final ReachabilityEngine engine = new ReachabilityEngine();
    private final PackageVersion pkg = new PackageVersion("Maven", "fixture:lib", "1");
    private final Advisory advisory = new Advisory("TEST", "", Set.of(), "UNKNOWN", Set.of(), Set.of(), Set.of());
    private final Key key = new Key(pkg, advisory.id());
    private final Lookup lookup = new Lookup(pkg, Instant.EPOCH, Status.COMPLETE, List.of(advisory));
    private final Method a = method("a"), b = method("b"), c = method("c"), d = method("d");
    private final Method target = new Method("Lib", "run", List.of("int"));

    private Method method(String name) {
        return new Method("App", name, List.of());
    }

    private CallGraph graph(Set<Method> roots, List<String> diagnostics) {
        return new CallGraph(Set.of("App"), Set.of(a, b, c, d), roots,
                List.of(new Call(a, b, 1), new Call(b, c, 2), new Call(c, a, 3),
                        new Call(c, target, 4), new Call(d, target, 5)), diagnostics);
    }

    private Mapping mapping(Method... methods) {
        return new Mapping(Set.of(methods), "Reviewed test fixture", true);
    }

    private Finding finding(CallGraph graph, Mapping mapping) {
        return engine.analyze(graph, List.of(lookup), Map.of(key, mapping)).findings().getFirst();
    }

    @Test
    void shortestAcrossEntriesAndTargetsDespiteRecursion() {
        var graph = graph(Set.of(a, d), List.of());
        var result = finding(graph, mapping(c, target));
        assertEquals(REACHABLE, result.classification());
        assertEquals(List.of(d, target), result.shortestPath());
        assertEquals(List.of(a), finding(graph, mapping(a)).shortestPath());
        assertEquals(List.of(a, b, c, target), List.copyOf(new CallPaths(graph).depthFirst(a)));
    }

    @Test
    void negativeRequiresRepresentedTargetsAndNoKnownGaps() {
        var graph = graph(Set.of(d), List.of());
        var result = finding(graph, mapping(b, c));
        assertEquals(UNREACHABLE_WITHIN_ANALYZED_GRAPH, result.classification());
        assertTrue(result.shortestPath().isEmpty());
        assertEquals(UNKNOWN, finding(graph, new Mapping(Set.of(c), "fixture", false)).classification());
        assertEquals(UNKNOWN, finding(graph(Set.of(), List.of()), mapping(c)).classification());
        assertEquals(UNKNOWN, finding(graph(Set.of(d), List.of("unresolved")), mapping(c)).classification());
        var otherOverload = new Method("Lib", "run", List.of("long"));
        assertEquals(UNKNOWN, finding(graph, mapping(otherOverload)).classification());
    }

    @Test
    void doesNotInferMethodsFromPackageOrDifferentVersion() {
        var other = new Key(new PackageVersion("Maven", pkg.name(), "2"), advisory.id());
        var report = engine.analyze(graph(Set.of(a), List.of()), List.of(lookup),
                Map.of(other, mapping(target), new Key(pkg, "OTHER"), mapping(target)));
        var result = report.findings().getFirst();
        assertEquals(UNKNOWN, result.classification());
        assertEquals(Set.of(Gap.MISSING_MAPPING), result.gaps());
        assertThrows(IllegalArgumentException.class, () -> new Mapping(Set.of(a), " ", true));
        assertThrows(IllegalArgumentException.class, () -> mapping());
    }

    @Test
    void keepsPartialAndFailedLookups() {
        var failed = new Lookup(pkg, Instant.EPOCH, Status.UNAVAILABLE, List.of());
        var partial = new Lookup(pkg, Instant.EPOCH, Status.RATE_LIMITED, List.of(advisory));
        var report = engine.analyze(graph(Set.of(d), List.of()), List.of(failed, partial), Map.of(key, mapping(c)));
        assertEquals(List.of(failed, partial), report.incompleteLookups());
        assertEquals(UNKNOWN, report.findings().getFirst().classification());
        assertEquals(Set.of(Gap.INCOMPLETE_LOOKUP), report.findings().getFirst().gaps());
    }

    @Test
    void phaseThreeReadersPreserveObservedPathAndDiagnostics() throws IOException {
        var analyzer = new JavaAnalyzer();
        String fixture = "com/blastradius/analysis/fixture";
        var abs = new Method("java.lang.Math", "abs", List.of("int"));
        for (var graph : List.of(analyzer.analyzeSources(Path.of("src/test/java", fixture), List.of()),
                analyzer.analyzeBytecode(Path.of("target/test-classes", fixture)))) {
            var result = finding(graph, mapping(abs));
            assertEquals(REACHABLE, result.classification());
            assertEquals(List.of("main", "run", "abs"), result.shortestPath().stream().map(Method::name).toList());
            assertTrue(result.gaps().contains(Gap.GRAPH_DIAGNOSTICS));
        }
    }

    @Test
    void handlesDeepGraphsIteratively() {
        var methods = new HashSet<Method>();
        var calls = new ArrayList<Call>();
        methods.add(a);
        Method last = a;
        for (int i = 0; i < 10000; i++) {
            var next = method("m" + i);
            methods.add(next);
            calls.add(new Call(last, next, i + 1));
            last = next;
        }
        var paths = new CallPaths(new CallGraph(Set.of("App"), methods, Set.of(a), calls, List.of()));
        assertEquals(10001, paths.depthFirst(a).size());
        assertEquals(10001, paths.shortestPath(Set.of(last)).size());
    }
}
