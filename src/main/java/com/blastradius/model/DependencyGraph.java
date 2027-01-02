package com.blastradius.model;

import java.util.List;
import java.util.Set;

/** Selected artifacts and directed dependency edges, including the application root. */
public record DependencyGraph(Artifact root, Set<Artifact> nodes, List<Edge> edges) {
    public DependencyGraph {
        nodes = Set.copyOf(nodes);
        edges = List.copyOf(edges);
    }

    public record Artifact(String groupId, String artifactId, String version,
                           String extension, String classifier) {}

    public record Edge(Artifact from, Artifact to, String scope) {}
}
