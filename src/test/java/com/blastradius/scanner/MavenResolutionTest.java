package com.blastradius.scanner;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class MavenResolutionTest {
    @TempDir Path dir;
    private PomScanner scanner;
    private Path repo;

    @BeforeEach
    void setup() throws IOException {
        repo = Files.createDirectory(dir.resolve("cache"));
        scanner = new PomScanner(repo);
    }

    private String dependency(String name, String version, String extra) {
        return "<dependency><groupId>demo</groupId><artifactId>" + name + "</artifactId>"
                + (version == null ? "" : "<version>" + version + "</version>")
                + extra + "</dependency>";
    }

    private String dependencies(String... entries) {
        return "<dependencies>" + String.join("", entries) + "</dependencies>";
    }

    private String managed(String... entries) {
        return "<dependencyManagement>" + dependencies(entries) + "</dependencyManagement>";
    }

    private Path write(Path path, String body) throws IOException {
        Files.createDirectories(path.getParent());
        return Files.writeString(path, "<project xmlns=\"http://maven.apache.org/POM/4.0.0\">"
                + "<modelVersion>4.0.0</modelVersion>" + body + "</project>");
    }

    private Path descriptor(String name, String version, String body) throws IOException {
        return write(repo.resolve("demo/" + name + "/" + version + "/" + name + "-" + version + ".pom"),
                "<groupId>demo</groupId><artifactId>" + name + "</artifactId><version>"
                        + version + "</version>" + body);
    }

    private Path app(String body) throws IOException {
        return write(dir.resolve("pom.xml"), """
                <groupId>demo</groupId><artifactId>app</artifactId><version>1</version>
                """ + body);
    }

    @Test
    void onlyEffectiveProjectDependenciesAreDirect() throws IOException {
        String hidden = dependency("hidden", "1", "");
        var pom = app(managed(hidden) + """
                <build><plugins><plugin><artifactId>example</artifactId><version>1</version>
                %s</plugin></plugins></build>
                <profiles><profile><id>inactive</id>%s</profile></profiles>
                """.formatted(dependencies(hidden), dependencies(hidden))
                + dependencies(dependency("visible", "1", "<scope>runtime</scope>")));
        assertEquals(List.of("demo:visible:1:runtime"),
                scanner.scanDependencies(pom).stream().map(Object::toString).toList());
    }

    @Test
    void inheritsParentAndResolvesNestedPropertiesAndImportedBom() throws IOException {
        descriptor("bom", "2", "<packaging>pom</packaging>" + managed(dependency("lib", "5", "")));
        app("""
                <packaging>pom</packaging>
                <properties><major>2</major><bom.version>${major}</bom.version></properties>
                """ + managed(dependency("bom", "${bom.version}", "<type>pom</type><scope>import</scope>"))
                + dependencies(dependency("base", "${project.version}", "")));
        var child = write(dir.resolve("module/pom.xml"), """
                <parent><groupId>demo</groupId><artifactId>app</artifactId><version>1</version></parent>
                <artifactId>child</artifactId>
                """ + dependencies(dependency("lib", null, "")));
        assertThrows(IllegalArgumentException.class, () -> scanner.scanDependencies(child));
        assertEquals(Set.of("demo:lib:5:compile", "demo:base:1:compile"),
                scanner.scanDependencies(child, dir).stream().map(Object::toString).collect(Collectors.toSet()));
    }

    @Test
    void retainsBothPathsToManagedVersionAndHonorsExclusions() throws IOException {
        descriptor("shared", "3", "");
        descriptor("left", "1", dependencies(dependency("shared", "1", ""),
                dependency("opt", "1", "<optional>true</optional>"),
                dependency("test", "1", "<scope>test</scope>"), dependency("excluded", "1", "")));
        descriptor("right", "1", dependencies(dependency("shared", "2", "")));
        var pom = app(managed(dependency("shared", "3", "")) + dependencies(dependency("left", "1", """
                <exclusions><exclusion><groupId>demo</groupId><artifactId>excluded</artifactId></exclusion></exclusions>
                """), dependency("right", "1", "")));
        var graph = scanner.scanGraph(pom);
        assertEquals(4, graph.nodes().size());
        assertEquals(4, graph.edges().size());
        assertEquals(Set.of("left", "right"), graph.edges().stream()
                .filter(e -> e.to().artifactId().equals("shared") && e.to().version().equals("3"))
                .map(e -> e.from().artifactId()).collect(Collectors.toSet()));
    }

    @Test
    void resolvesNearestVersionAndTerminatesCycles() throws IOException {
        descriptor("a", "1", dependencies(dependency("b", "1", "")));
        descriptor("b", "1", "");
        descriptor("b", "2", dependencies(dependency("a", "1", "")));
        var graph = scanner.scanGraph(app(dependencies(dependency("a", "1", ""), dependency("b", "2", ""))));
        assertEquals(3, graph.nodes().size());
        assertTrue(graph.nodes().stream().anyMatch(n -> n.artifactId().equals("b") && n.version().equals("2")));
    }

    @Test
    void missingDescriptorFailsInsteadOfReturningPartialGraph() throws IOException {
        var pom = app(dependencies(dependency("absent", "1", "")));
        assertThrows(IllegalStateException.class, () -> scanner.scanGraph(pom));
    }

    @Test
    void activatesJdkProfileWithoutImportingEnvironment() throws IOException {
        var pom = app("""
                <profiles><profile><id>java21</id><activation><jdk>[21,)</jdk></activation>
                <dependencies><dependency><groupId>demo</groupId><artifactId>active</artifactId>
                <version>1</version></dependency></dependencies></profile></profiles>
                """);
        assertEquals("active", scanner.scanDependencies(pom).getFirst().getArtifactId());
    }

    @Test
    void rejectsDoctypeAndUnresolvedVersion() throws IOException {
        var pom = app(dependencies(dependency("lib", "${missing}", "")));
        assertThrows(IllegalArgumentException.class, () -> scanner.scanDependencies(pom));
        Files.writeString(pom, "<!DOCTYPE project [<!ENTITY x SYSTEM 'file:///no'>]><project>&x;</project>");
        assertThrows(IllegalArgumentException.class, () -> scanner.scanDependencies(pom));
    }
}
