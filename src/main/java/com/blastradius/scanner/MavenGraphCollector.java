package com.blastradius.scanner;

import com.blastradius.model.DependencyGraph;
import com.blastradius.model.DependencyGraph.Artifact;
import com.blastradius.model.DependencyGraph.Edge;
import org.apache.maven.model.Model;
import org.apache.maven.repository.internal.MavenRepositorySystemUtils;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.artifact.DefaultArtifactType;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.collection.DependencyCollectionException;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.graph.Exclusion;
import org.eclipse.aether.repository.LocalRepository;
import org.eclipse.aether.supplier.RepositorySystemSupplier;
import org.eclipse.aether.util.graph.transformer.ConflictResolver;
import org.eclipse.aether.util.repository.SimpleArtifactDescriptorPolicy;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;

record MavenGraphCollector(Path repository) {
    DependencyGraph collect(Model model) {
        var system = new RepositorySystemSupplier().get();
        try {
            var session = MavenRepositorySystemUtils.newSession();
            session.setOffline(true);
            session.setSystemProperty("java.version", System.getProperty("java.version"));
            session.setIgnoreArtifactDescriptorRepositories(true);
            session.setArtifactDescriptorPolicy(new SimpleArtifactDescriptorPolicy(false, false));
            session.setConfigProperty(ConflictResolver.CONFIG_PROP_VERBOSE, true);
            // Simple layout also accepts descriptors cached from a different repository ID.
            session.setLocalRepositoryManager(system.newLocalRepositoryManager(session,
                    new LocalRepository(repository.toFile(), "simple")));

            var request = new CollectRequest();
            request.setRootArtifact(new DefaultArtifact(model.getGroupId(), model.getArtifactId(),
                    model.getPackaging(), model.getVersion()));
            for (var d : model.getDependencies()) {
                request.addDependency(convert(d, session));
            }
            if (model.getDependencyManagement() != null) {
                for (var d : model.getDependencyManagement().getDependencies()) {
                    request.addManagedDependency(convert(d, session));
                }
            }
            return graph(system.collectDependencies(session, request).getRoot());
        } catch (DependencyCollectionException e) {
            throw new IllegalStateException("Incomplete Maven graph. Check the offline POM cache.", e);
        } finally {
            system.shutdown();
        }
    }

    private Dependency convert(org.apache.maven.model.Dependency d, RepositorySystemSession session) {
        var type = session.getArtifactTypeRegistry().get(d.getType());
        if (type == null) type = new DefaultArtifactType(d.getType());
        var artifact = new DefaultArtifact(d.getGroupId(), d.getArtifactId(), d.getClassifier(),
                type.getExtension(), d.getVersion(), type);
        var exclusions = d.getExclusions().stream()
                .map(e -> new Exclusion(e.getGroupId(), e.getArtifactId(), "*", "*")).toList();
        return new Dependency(artifact, d.getScope(), d.getOptional() == null ? null : d.isOptional(), exclusions);
    }

    private DependencyGraph graph(DependencyNode root) {
        var nodes = new LinkedHashSet<Artifact>();
        var edges = new ArrayList<Edge>();
        var queue = new ArrayDeque<DependencyNode>();
        queue.add(root);
        while (!queue.isEmpty()) {
            var current = queue.remove();
            var from = artifact(current);
            if (!nodes.add(from)) continue;
            for (var child : current.getChildren()) {
                // Verbose resolution preserves alternate incoming edges to the selected version.
                var winner = (DependencyNode) child.getData().get(ConflictResolver.NODE_DATA_WINNER);
                var selected = winner == null ? child : winner;
                edges.add(new Edge(from, artifact(selected), selected.getDependency().getScope()));
                queue.add(selected);
            }
        }
        return new DependencyGraph(artifact(root), nodes, edges);
    }

    private Artifact artifact(DependencyNode node) {
        var a = node.getArtifact();
        return new Artifact(a.getGroupId(), a.getArtifactId(), a.getVersion(),
                a.getExtension(), a.getClassifier());
    }
}
