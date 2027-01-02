package com.blastradius.reachability;

import com.blastradius.analysis.CallGraph;
import com.blastradius.analysis.CallGraph.Method;

import java.util.*;

/** One multi-source breadth-first search per graph, independent of advisory count. */
public final class CallPaths {
    private static final Comparator<Method> ORDER = Comparator.comparing(Method::owner)
            .thenComparing(Method::name).thenComparing(m -> String.join(",", m.parameters()));
    private final Map<Method, List<Method>> successors = new HashMap<>();
    private final Map<Method, Method> parent = new HashMap<>();
    private final Map<Method, Integer> distance = new HashMap<>();
    private final Set<Method> represented = new HashSet<>();

    public CallPaths(CallGraph graph) {
        represented.addAll(graph.methods());
        for (var call : graph.calls()) {
            successors.computeIfAbsent(call.caller(), ignored -> new ArrayList<>()).add(call.target());
            represented.add(call.target());
        }
        successors.values().forEach(list -> list.sort(ORDER));
        var queue = new ArrayDeque<Method>();
        graph.entryPoints().stream().filter(graph.methods()::contains).sorted(ORDER).forEach(entry -> {
            distance.put(entry, 0);
            queue.add(entry);
        });
        while (!queue.isEmpty()) {
            var current = queue.removeFirst();
            for (var next : successors.getOrDefault(current, List.of())) {
                if (distance.putIfAbsent(next, distance.get(current) + 1) == null) {
                    parent.put(next, current);
                    queue.addLast(next);
                }
            }
        }
    }

    public boolean contains(Method method) {
        return represented.contains(method);
    }

    /** Includes the entry and target. An entry that is itself a target has distance zero. */
    public List<Method> shortestPath(Set<Method> targets) {
        var nearest = targets.stream().filter(distance::containsKey)
                .min(Comparator.comparingInt((Method m) -> distance.get(m)).thenComparing(ORDER));
        var path = new ArrayDeque<Method>();
        for (var m = nearest.orElse(null); m != null; m = parent.get(m)) path.addFirst(m);
        return List.copyOf(path);
    }

    /** Explore one entry independently, without recursion or a stack-depth limit. */
    public Set<Method> depthFirst(Method start) {
        if (!represented.contains(start)) return Set.of();
        var stack = new ArrayDeque<Method>();
        var visited = new LinkedHashSet<Method>();
        stack.push(start);
        while (!stack.isEmpty()) {
            var current = stack.pop();
            if (visited.add(current)) {
                for (var next : successors.getOrDefault(current, List.of()).reversed()) stack.push(next);
            }
        }
        return Collections.unmodifiableSet(visited);
    }
}
