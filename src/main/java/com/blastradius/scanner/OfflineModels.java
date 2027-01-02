package com.blastradius.scanner;

import org.apache.maven.model.Dependency;
import org.apache.maven.model.Parent;
import org.apache.maven.model.Repository;
import org.apache.maven.model.building.ModelSource;
import org.apache.maven.model.resolution.ModelResolver;
import org.apache.maven.model.resolution.UnresolvableModelException;

import java.io.IOException;
import java.nio.file.Path;

/** Read parent and imported BOM descriptors from a trusted Maven-layout cache. */
record OfflineModels(Path repository) implements ModelResolver {
    public ModelSource resolveModel(String group, String artifact, String version)
            throws UnresolvableModelException {
        try {
            for (String part : new String[]{group, artifact, version}) {
                if (part == null || !part.matches("[a-zA-Z0-9_+.-]+") || part.contains("..")) {
                    throw new IOException("Invalid or unsupported Maven coordinate");
                }
            }
            Path pom = repository.resolve(group.replace('.', '/')).resolve(artifact)
                    .resolve(version).resolve(artifact + "-" + version + ".pom");
            return new SafePom(pom, repository);
        } catch (IOException e) {
            throw new UnresolvableModelException(e, group, artifact, version);
        }
    }

    public ModelSource resolveModel(Parent p) throws UnresolvableModelException {
        return resolveModel(p.getGroupId(), p.getArtifactId(), p.getVersion());
    }

    public ModelSource resolveModel(Dependency d) throws UnresolvableModelException {
        return resolveModel(d.getGroupId(), d.getArtifactId(), d.getVersion());
    }

    // Never honor repository URLs supplied by a scanned project.
    public void addRepository(Repository ignored) {}
    public void addRepository(Repository ignored, boolean replace) {}
    public ModelResolver newCopy() { return this; }
}
