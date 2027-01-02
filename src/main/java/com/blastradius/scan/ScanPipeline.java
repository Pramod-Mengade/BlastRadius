package com.blastradius.scan;

import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.blastradius.model.DependencyGraph;
import com.blastradius.reachability.ReachabilityEngine.Key;
import com.blastradius.reachability.ReachabilityEngine.Mapping;
import com.blastradius.risk.RiskAnalyzer;
import com.blastradius.scanner.PomScanner;
import com.blastradius.vulnerability.AdvisorySource.Lookup;
import com.blastradius.vulnerability.VulnerabilityScanner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@EnableConfigurationProperties(RiskPolicy.class)
public class ScanPipeline {
    public interface ReviewedMappings {
        Map<Key, Mapping> forProject(String project);
    }

    public record Report(int schemaVersion, UUID scanId, String project, DependencyGraph dependencies,
                         List<Lookup> lookups, RiskAnalyzer.Assessment assessment, boolean partial,
                         boolean reusedSources, DependencyChanges comparison, RiskPolicy.Decision policy) {}

    private final String root;
    private final PomScanner scanner;
    private final IncrementalSources sources;
    private final ScanStore store;
    private final RiskPolicy policy;
    private final VulnerabilityScanner vulnerabilities;
    private final RiskAnalyzer risk;
    private final ReviewedMappings mappings;

    public ScanPipeline(@Value("${blastradius.projects-root}") String root, PomScanner scanner,
                        IncrementalSources sources, ScanStore store, RiskPolicy policy, VulnerabilityScanner vulnerabilities, RiskAnalyzer risk,
                        Optional<ReviewedMappings> mappings) {
        this.root = root;
        this.scanner = scanner;
        this.sources = sources;
        this.store = store;
        this.policy = policy;
        this.vulnerabilities = vulnerabilities;
        this.risk = risk;
        this.mappings = mappings.orElse(project -> Map.of());
    }

    Path project(String name) {
        if (root.isBlank()) throw new ScanError(503, "PROJECTS_ROOT_UNCONFIGURED");
        try {
            var base = Path.of(root).toRealPath();
            var dir = base.resolve(name).toRealPath();
            if (!base.equals(dir.getParent()) || !name.equals(dir.getFileName().toString())
                    || !Files.isRegularFile(dir.resolve("pom.xml"), LinkOption.NOFOLLOW_LINKS)) {
                throw new ScanError(404, "PROJECT_NOT_FOUND");
            }
            return dir;
        } catch (IOException e) {
            throw new ScanError(404, "PROJECT_NOT_FOUND");
        }
    }

    Report run(ScanStore.Summary scan) throws IOException {
        var dir = project(scan.project());
        var dependencies = scanner.scanGraph(dir.resolve("pom.xml"));
        var source = dir.resolve("src/main/java");
        var analysis = sources.read(source);
        var lookups = vulnerabilities.scan(dependencies);
        var assessment = risk.analyze(analysis.graph(), lookups, mappings.forProject(scan.project()));
        return new Report(2, scan.id(), scan.project(), dependencies, lookups, assessment, RiskPolicy.partial(assessment),
                analysis.reused(), store.compare(scan.project(), dependencies), policy.evaluate(assessment));
    }
}
