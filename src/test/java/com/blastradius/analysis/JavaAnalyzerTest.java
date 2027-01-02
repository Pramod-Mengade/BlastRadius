package com.blastradius.analysis;

import com.blastradius.analysis.CallGraph.Method;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JavaAnalyzerTest {
    private static final String FIXTURE = "com/blastradius/analysis/fixture";
    private static final String APP = "com.blastradius.analysis.fixture.App";
    private static final String WORKER = "com.blastradius.analysis.fixture.Worker";
    private final JavaAnalyzer analyzer = new JavaAnalyzer();

    @Test
    void sourceAndBytecodeAgreeOnOverloadsAndEntryPoints() throws IOException {
        var source = analyzer.analyzeSources(Path.of("src/test/java", FIXTURE), List.of());
        var bytecode = analyzer.analyzeBytecode(Path.of("target/test-classes", FIXTURE));
        var main = new Method(APP, "main", List.of("java.lang.String[]"));
        var endpoint = new Method(APP, "endpoint", List.of());
        for (var graph : List.of(source, bytecode)) {
            assertEquals(Set.of(APP, WORKER), graph.classes());
            assertEquals(Set.of(main, endpoint), graph.entryPoints(), graph.diagnostics().toString());
            assertEdge(graph, main, new Method(WORKER, "<init>", List.of()));
            assertEdge(graph, main, new Method(WORKER, "run", List.of("int")));
            assertEdge(graph, endpoint, new Method(WORKER, "run", List.of("java.lang.String")));
            assertEdge(graph, new Method(WORKER, "run", List.of("int")),
                    new Method("java.lang.Math", "abs", List.of("int")));
            assertTrue(graph.calls().stream().noneMatch(c -> c.caller().name().equals("deferred")));
        }
        assertTrue(source.diagnostics().stream().anyMatch(s -> s.contains("Deferred")));
        assertTrue(bytecode.diagnostics().stream().anyMatch(s -> s.contains("invokedynamic")));
    }

    private void assertEdge(CallGraph graph, Method from, Method to) {
        assertTrue(graph.methods().contains(from));
        assertTrue(graph.calls().stream().anyMatch(c -> c.caller().equals(from)
                && c.target().equals(to) && c.line() > 0), graph::toString);
    }

    @Test
    void reportsMissingSymbolsAndBrokenFiles(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("Bad.java"), "class Bad {");
        Files.writeString(dir.resolve("Ok.java"), "class Ok { void f(){ Missing.call(); } }");
        var graph = analyzer.analyzeSources(dir, List.of());
        assertTrue(graph.calls().isEmpty());
        assertEquals(1, graph.methods().size());
        assertTrue(graph.diagnostics().stream().anyMatch(d -> d.contains("Cannot parse")));
        assertTrue(graph.diagnostics().stream().anyMatch(d -> d.contains("Unresolved invocation")));
        Files.write(dir.resolve("Bad.class"), new byte[]{0});
        assertTrue(analyzer.analyzeBytecode(dir).diagnostics().stream()
                .anyMatch(d -> d.contains("Invalid or unsupported")));
    }

    @Test
    void resolvesExternalLibraryOnlyWithSuppliedJar(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("Client.java"), """
                import org.objectweb.asm.Type;
                class Client { void read() { Type.getType("I"); } }
                """);
        var jar = Path.of(org.objectweb.asm.Type.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertTrue(analyzer.analyzeSources(dir, List.of()).calls().isEmpty());
        var graph = analyzer.analyzeSources(dir, List.of(jar));
        assertEdge(graph, new Method("Client", "read", List.of()),
                new Method("org.objectweb.asm.Type", "getType", List.of("java.lang.String")));
    }

    @Test
    void handlesNestedTypesAndRecursion(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("Outer.java"), """
                class Outer {
                    static class Inner { void recursive(){ recursive(); } }
                    public static void main(String... args) { new Inner().recursive(); }
                }
                """);
        var graph = analyzer.analyzeSources(dir, List.of());
        var recursive = new Method("Outer.Inner", "recursive", List.of());
        assertEdge(graph, recursive, recursive);
        assertEquals(1, graph.entryPoints().size());
    }
}
