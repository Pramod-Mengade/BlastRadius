package com.blastradius.scan;

import com.blastradius.model.DependencyGraph;
import java.util.*;

public record DependencyChanges(UUID baseline, List<Change> changes) {
    public record Change(String artifact, String before, String after) {}

    static DependencyChanges compare(UUID baseline, DependencyGraph previous, DependencyGraph current) {
        var before = versions(previous);
        var after = versions(current);
        var names = new TreeSet<>(before.keySet());
        names.addAll(after.keySet());
        return new DependencyChanges(baseline, names.stream()
                .filter(k -> !Objects.equals(before.get(k), after.get(k)))
                .map(k -> new Change(k, before.get(k), after.get(k))).toList());
    }

    private static Map<String, String> versions(DependencyGraph graph) {
        var result = new HashMap<String, String>();
        for (var node : graph.nodes()) {
            if (node.equals(graph.root())) continue;
            String key = node.groupId() + ":" + node.artifactId() + ":" + node.extension()
                    + (node.classifier().isEmpty() ? "" : ":" + node.classifier());
            result.put(key, node.version());
        }
        return result;
    }
}
