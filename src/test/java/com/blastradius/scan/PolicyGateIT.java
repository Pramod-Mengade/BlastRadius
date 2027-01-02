package com.blastradius.scan;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Explicit Maven policy gate. Excluded from Surefire's default test patterns. */
@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:gate", "spring.datasource.password="})
class PolicyGateIT {
    private static final Path PROJECT = Path.of(System.getProperty("scan.project", ".")).toAbsolutePath().normalize();

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("blastradius.projects-root", () -> PROJECT.getParent().toString());
    }

    @Test
    void enforce(@Autowired ScanPipeline pipeline, @Autowired ScanStore store,
                 @Autowired ObjectMapper json) throws Exception {
        assertEquals("true", System.getenv("BLASTRADIUS_ALLOW_OSV"), "Explicit OSV approval required");
        var scan = store.create(PROJECT.getFileName().toString());
        var report = pipeline.run(scan);
        Files.write(Path.of("target/blastradius-report.json"), json.writeValueAsBytes(report));
        var decision = report.policy();
        assertTrue(decision.passed(), () -> "BlastRadius policy rejected this build. Violations: "
                + decision.violations().size() + ". See target/blastradius-report.json");
    }
}
