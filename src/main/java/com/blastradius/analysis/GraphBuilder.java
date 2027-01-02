package com.blastradius.analysis;

import com.blastradius.analysis.CallGraph.Call;
import com.blastradius.analysis.CallGraph.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class GraphBuilder {
    private static final Set<String> MAPPINGS = Set.of("GetMapping", "PostMapping", "PutMapping",
            "DeleteMapping", "PatchMapping", "RequestMapping");
    static final String WEB = "org.springframework.web.bind.annotation.";

    final Set<String> classes = new LinkedHashSet<>();
    final Set<Method> methods = new LinkedHashSet<>();
    final Set<Method> entries = new LinkedHashSet<>();
    final List<Call> calls = new ArrayList<>();
    final List<String> diagnostics = new ArrayList<>();

    void declare(Method method, boolean publicStaticVoid) {
        methods.add(method);
        if (publicStaticVoid && method.name().equals("main")
                && method.parameters().equals(List.of("java.lang.String[]"))) entries.add(method);
    }

    void annotation(Method method, String name) {
        if (name.startsWith(WEB) && MAPPINGS.contains(name.substring(WEB.length()))) entries.add(method);
    }

    CallGraph build() {
        if (classes.isEmpty()) diagnostics.add("No classes analyzed");
        if (entries.isEmpty()) diagnostics.add("No recognized entry points");
        return new CallGraph(classes, methods, entries, calls, diagnostics);
    }
}
