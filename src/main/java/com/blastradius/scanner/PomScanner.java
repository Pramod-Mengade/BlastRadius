package com.blastradius.scanner;

import com.blastradius.model.DependencyGraph;
import com.blastradius.model.DependencyInfo;
import org.apache.maven.model.Model;
import org.apache.maven.model.building.DefaultModelBuilderFactory;
import org.apache.maven.model.building.DefaultModelBuildingRequest;
import org.apache.maven.model.building.ModelBuildingException;
import org.apache.maven.model.building.ModelBuildingRequest;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

@Component
public class PomScanner {
    private final Path repository;

    public PomScanner() {
        this(Path.of(System.getProperty("user.home"), ".m2", "repository"));
    }

    public PomScanner(Path repository) {
        this.repository = repository.toAbsolutePath().normalize();
    }

    public List<DependencyInfo> scanDependencies(Path pom) {
        return scanDependencies(pom, pom.toAbsolutePath().getParent());
    }

    public List<DependencyInfo> scanDependencies(Path pom, Path projectRoot) {
        return effectiveModel(pom, projectRoot).getDependencies().stream()
                .map(d -> new DependencyInfo(d.getGroupId(), d.getArtifactId(),
                        d.getVersion(), d.getScope()))
                .toList();
    }

    public DependencyGraph scanGraph(Path pom) {
        return scanGraph(pom, pom.toAbsolutePath().getParent());
    }

    public DependencyGraph scanGraph(Path pom, Path projectRoot) {
        return new MavenGraphCollector(repository).collect(effectiveModel(pom, projectRoot));
    }

    private Model effectiveModel(Path pom, Path projectRoot) {
        try {
            var platform = new Properties();
            platform.setProperty("java.version", System.getProperty("java.version"));
            var request = new DefaultModelBuildingRequest()
                    .setSystemProperties(platform)
                    .setModelSource(new SafePom(pom, projectRoot))
                    .setModelResolver(new OfflineModels(repository))
                    .setValidationLevel(ModelBuildingRequest.VALIDATION_LEVEL_MAVEN_3_0)
                    .setProcessPlugins(false);
            return new DefaultModelBuilderFactory().newInstance().build(request).getEffectiveModel();
        } catch (IOException | ModelBuildingException e) {
            throw new IllegalArgumentException("Cannot build effective Maven model for " + pom, e);
        }
    }
}
