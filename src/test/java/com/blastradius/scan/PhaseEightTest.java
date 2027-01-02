package com.blastradius.scan;

import com.blastradius.analysis.JavaAnalyzer;
import com.blastradius.model.DependencyGraph;
import com.blastradius.model.DependencyGraph.Artifact;
import com.blastradius.reachability.ReachabilityEngine.*;
import com.blastradius.risk.RiskAnalyzer.Assessment;
import com.blastradius.risk.RiskAnalyzer.Risk;
import com.blastradius.vulnerability.AdvisorySource.PackageVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class PhaseEightTest {
    @Test
    void sourceCacheTracksContentPathsAndDeletions(@TempDir Path root) throws Exception {
        var cache = new IncrementalSources(new JavaAnalyzer());
        var file = root.resolve("App.java");
        Files.writeString(file, "class App { void a(){} }");
        assertFalse(cache.read(root).reused());
        assertTrue(cache.read(root).reused());
        Files.writeString(file, "class App { void b(){} }");
        var edited = cache.read(root);
        assertFalse(edited.reused());
        assertEquals("b", edited.graph().methods().iterator().next().name());
        Files.move(file, root.resolve("Other.java"));
        assertFalse(cache.read(root).reused());
        Files.delete(root.resolve("Other.java"));
        assertTrue(cache.read(root).graph().methods().isEmpty());
    }

    @Test
    void comparesArtifactsIncludingClassifiersWithoutCountingProject() {
        var app = new Artifact("demo", "app", "1", "jar", "");
        var old = new Artifact("demo", "lib", "1", "jar", "");
        var updated = new Artifact("demo", "lib", "2", "jar", "");
        var removed = new Artifact("demo", "lib", "1", "jar", "tests");
        var added = new Artifact("demo", "other", "3", "jar", "");
        var changes = DependencyChanges.compare(UUID.randomUUID(),
                new DependencyGraph(app, Set.of(app, old, removed), List.of()),
                new DependencyGraph(app, Set.of(app, updated, added), List.of()));
        assertEquals(List.of(new DependencyChanges.Change("demo:lib:jar","1","2"),
                new DependencyChanges.Change("demo:lib:jar:tests","1",null),
                new DependencyChanges.Change("demo:other:jar",null,"3")), changes.changes());
    }

    @Test
    void inclusiveThresholdAndIndependentReachabilityRule() {
        var key = new Key(new PackageVersion("Maven", "demo:lib", "1"), "TEST");
        var finding = new Finding(key, Classification.REACHABLE, List.of(), Set.of(), "fixture");
        var risk = new Risk(null, finding, 55, 30, 85, List.of());
        var report = new Assessment(List.of(risk), List.of(), List.of());
        assertFalse(new RiskPolicy(85, false, false).evaluate(report).passed());
        assertFalse(new RiskPolicy(86, true, false).evaluate(report).passed());
        assertTrue(new RiskPolicy(86, false, true).evaluate(report).passed());
        assertThrows(IllegalArgumentException.class, () -> new RiskPolicy(101, true, true));
    }

    @Test
    void diagnosticsCanFailAnEmptyReport() {
        var report = new Assessment(List.of(), List.of(), List.of("Missing source"));
        assertFalse(new RiskPolicy(85, true, true).evaluate(report).passed());
        assertTrue(new RiskPolicy(85, true, false).evaluate(report).passed());
    }
}
