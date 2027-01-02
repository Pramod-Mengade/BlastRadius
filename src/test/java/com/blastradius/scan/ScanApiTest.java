package com.blastradius.scan;

import com.blastradius.analysis.CallGraph.Method;
import com.blastradius.reachability.ReachabilityEngine.Key;
import com.blastradius.reachability.ReachabilityEngine.Mapping;
import com.blastradius.scanner.PomScanner;
import com.blastradius.vulnerability.AdvisorySource;
import com.blastradius.vulnerability.AdvisorySource.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=${SCAN_TEST_URL:jdbc:h2:mem:scanapi}",
        "spring.datasource.username=${SCAN_TEST_USER:postgres}",
        "spring.datasource.password=${SCAN_TEST_PASSWORD:}"})
class ScanApiTest {
    @TempDir static Path root;
    static final PackageVersion LIB = new PackageVersion("Maven", "demo:lib", "1");
    static final String API = "/api/v1/scans";
    @Autowired WebApplicationContext context;
    @Autowired ObjectMapper mapper;
    @Autowired ScanStore store;
    @MockitoBean AdvisorySource source;
    MockMvc mvc;

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registry) {
        registry.add("blastradius.projects-root", () -> root.toString());
    }

    @TestConfiguration
    static class Fixtures {
        @Bean @Primary
        PomScanner localScanner() {
            return new PomScanner(root.resolve("repo"));
        }

        @Bean
        ScanPipeline.ReviewedMappings reviews() {
            return project -> Map.of(new Key(LIB, "TEST"),
                    new Mapping(Set.of(new Method("demo.Lib", "run", List.of())), "Test only", true));
        }
    }

    @BeforeEach
    void setup() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        var project = root.resolve("sample");
        var src = Files.createDirectories(project.resolve("src/main/java/demo"));
        Files.writeString(src.resolve("App.java"), """
                package demo;
                public class App { public static void main(String[] args){ Lib.run(); } }
                """);
        Files.writeString(src.resolve("Lib.java"), "package demo; class Lib { static void run(){} }");
        var repo = Files.createDirectories(root.resolve("repo/demo/lib/1"));
        String header = "<project><modelVersion>4.0.0</modelVersion><groupId>demo</groupId>";
        Files.writeString(repo.resolve("lib-1.pom"), header + "<artifactId>lib</artifactId><version>1</version></project>");
        Files.writeString(project.resolve("pom.xml"), header + """
                <artifactId>app</artifactId><version>1</version>
                <dependencies><dependency><groupId>demo</groupId><artifactId>lib</artifactId>
                <version>1</version></dependency></dependencies></project>
                """);
    }

    private String submit(String project, String terminal) throws Exception {
        var result = mvc.perform(post(API).contentType("application/json")
                        .content("{\"project\":\"" + project + "\",\"allowOsv\":true}"))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn().getResponse();
        String location = result.getHeader("Location");
        for (int i = 0; i < 200; i++) {
            String body = mvc.perform(get(location)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            String state = mapper.readTree(body).path("status").asString();
            if (!Set.of("QUEUED", "RUNNING").contains(state)) {
                assertEquals(terminal, state, body);
                return location;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Scan timed out");
    }

    @Test
    void comparesConsecutiveReportsAndReusesSources() throws Exception {
        when(source.lookup(LIB)).thenReturn(new Lookup(LIB, Instant.EPOCH, Status.COMPLETE, List.of()));
        var first = submit("sample", "COMPLETED");
        var second = submit("sample", "COMPLETED");
        mvc.perform(get(second + "/report")).andExpect(status().isOk())
                .andExpect(jsonPath("$.comparison.baseline").value(first.substring(first.lastIndexOf('/') + 1)))
                .andExpect(jsonPath("$.comparison.changes").isEmpty())
                .andExpect(jsonPath("$.reusedSources").value(true))
                .andExpect(jsonPath("$.policy.passed").value(true));
    }

    @Test
    void persistsGraphAdvisoryAndPath() throws Exception {
        var advisory = new Advisory("TEST", "Fixture", Set.of(), "HIGH", Set.of(), Set.of("2"), Set.of());
        when(source.lookup(LIB)).thenReturn(new Lookup(LIB, Instant.EPOCH, Status.COMPLETE, List.of(advisory)));
        var location = submit("sample", "COMPLETED");
        mvc.perform(get(location + "/report")).andExpect(status().isOk())
                .andExpect(jsonPath("$.dependencies.edges[0].to.artifactId").value("lib"))
                .andExpect(jsonPath("$.assessment.ranked[0].advisory.id").value("TEST"))
                .andExpect(jsonPath("$.assessment.ranked[0].score").value(85))
                .andExpect(jsonPath("$.assessment.ranked[0].finding.shortestPath[1].name").value("run"));
        mvc.perform(get(API + "?size=1")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].project").value("sample"))
                .andExpect(jsonPath("$[0].report").doesNotExist());
    }

    @Test
    void preservesIncompleteCoverage() throws Exception {
        when(source.lookup(LIB)).thenReturn(new Lookup(LIB, Instant.EPOCH, Status.UNAVAILABLE, List.of()));
        var location = submit("sample", "PARTIAL");
        mvc.perform(get(location + "/report")).andExpect(status().isOk())
                .andExpect(jsonPath("$.assessment.incompleteLookups[0].status").value("UNAVAILABLE"));
    }

    @Test
    void failedScanHasNoReport() throws Exception {
        Files.writeString(Files.createDirectories(root.resolve("broken")).resolve("pom.xml"), "<bad/>");
        var location = submit("broken", "FAILED");
        mvc.perform(get(location + "/report")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_UNAVAILABLE"));
    }

    @Test
    void marksInterruptedWorkAndPreservesTerminalStates() {
        var queued = store.create("sample");
        var running = store.create("sample");
        var failed = store.create("sample");
        assertTrue(store.start(running.id()));
        assertFalse(store.start(running.id()));
        store.fail(failed.id(), "SCAN_FAILED");
        store.afterSingletonsInstantiated();
        assertEquals("INTERRUPTED", store.get(queued.id()).failure());
        assertEquals("INTERRUPTED", store.get(running.id()).failure());
        assertEquals("SCAN_FAILED", store.get(failed.id()).failure());
    }

    @Test
    void rejectsInvalidRequests() throws Exception {
        for (var body : List.of("{}", "{\"project\":\"sample\"}", "{\"project\":\"../x\",\"allowOsv\":true}", "{")) {
            mvc.perform(post(API).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(API + "?size=101")).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/invalid")).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }
}
