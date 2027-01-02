
package com.blastradius.scanner;

import com.blastradius.model.DependencyInfo;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PomScannerTest {

    private final PomScanner scanner = new PomScanner();

    @Test
    void shouldExtractDependencies() {

        Path pomPath = Path.of(
                "src/test/resources/sample-project/pom.xml"
        );

        List<DependencyInfo> dependencies =
                scanner.scanDependencies(pomPath);

        assertEquals(2, dependencies.size());

        DependencyInfo first = dependencies.get(0);

        assertEquals("org.springframework.boot", first.getGroupId());
        assertEquals("spring-boot-starter-web", first.getArtifactId());
        assertEquals("3.4.0", first.getVersion());
        assertEquals("compile", first.getScope());

        DependencyInfo second = dependencies.get(1);

        assertEquals("org.postgresql", second.getGroupId());
        assertEquals("postgresql", second.getArtifactId());
        assertEquals("42.7.4", second.getVersion());
        assertEquals("compile", second.getScope());
    }
}
