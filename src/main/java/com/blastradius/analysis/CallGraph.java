package com.blastradius.analysis;

import java.util.List;
import java.util.Set;

/** Declared methods are local. Calls can also point to external methods. */
public record CallGraph(Set<String> classes, Set<Method> methods, Set<Method> entryPoints,
                        List<Call> calls, List<String> diagnostics) {
    public CallGraph {
        classes = Set.copyOf(classes);
        methods = Set.copyOf(methods);
        entryPoints = Set.copyOf(entryPoints);
        calls = List.copyOf(calls);
        diagnostics = List.copyOf(diagnostics);
    }

    public record Method(String owner, String name, List<String> parameters) {
        public Method {
            parameters = List.copyOf(parameters);
        }
    }

    public record Call(Method caller, Method target, int line) {}
}
