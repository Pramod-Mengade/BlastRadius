package com.blastradius.analysis;

import com.blastradius.analysis.CallGraph.Call;
import com.blastradius.analysis.CallGraph.Method;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.ExplicitConstructorInvocationStmt;
import com.github.javaparser.resolution.declarations.ResolvedConstructorDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedMethodLikeDeclaration;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.javaparsermodel.JavaParserFacade;
import com.github.javaparser.symbolsolver.resolution.typesolvers.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class SourceReader {
    private final GraphBuilder graph = new GraphBuilder();
    private final MemoryTypeSolver project = new MemoryTypeSolver();
    private final CombinedTypeSolver solver = new CombinedTypeSolver(project, new ReflectionTypeSolver(true));
    private final JavaParser parser;
    private final List<CompilationUnit> units = new ArrayList<>();
    private final Map<Node, Method> callers = new IdentityHashMap<>();

    SourceReader(List<Path> classpath) throws IOException {
        for (Path jar : classpath) solver.add(new JarTypeSolver(jar));
        parser = new JavaParser(new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                .setSymbolResolver(new JavaSymbolSolver(solver)));
    }

    void parse(Path file) throws IOException {
        var result = parser.parse(file);
        if (!result.isSuccessful()) {
            graph.diagnostics.add("Cannot parse " + file.getFileName());
            return;
        }
        var unit = result.getResult().orElseThrow();
        units.add(unit);
        // Register the full source set before resolving cross-file calls.
        unit.walk(Node.class, node -> {
            if (node instanceof TypeDeclaration<?> type) {
                var name = type.getFullyQualifiedName();
                if (name.isEmpty() || !graph.classes.add(name.get())) {
                    problem(type, "Local or duplicate type");
                    return;
                }
                try {
                    project.addDeclaration(name.get(), JavaParserFacade.get(solver).getTypeDeclaration(type));
                } catch (RuntimeException e) {
                    problem(type, "Unresolved type");
                }
            }
        });
    }

    CallGraph finish() {
        for (var unit : units) unit.walk(Node.class, node -> {
            if (node instanceof CallableDeclaration<?> callable) declare(unit, callable);
            else if (node instanceof MethodCallExpr || node instanceof ObjectCreationExpr
                    || node instanceof ExplicitConstructorInvocationStmt) invocation(node);
            else if (node instanceof MethodReferenceExpr || node instanceof LambdaExpr
                    || node instanceof CompactConstructorDeclaration) problem(node, "Deferred or implicit body");
        });
        return graph.build();
    }

    private void declare(CompilationUnit unit, CallableDeclaration<?> node) {
        try {
            var resolved = node instanceof MethodDeclaration m ? m.resolve() : ((ConstructorDeclaration) node).resolve();
            Method method = id(resolved);
            callers.put(node, method);
            graph.declare(method, node instanceof MethodDeclaration m && m.isPublic() && m.isStatic()
                    && m.getType().isVoidType());
            for (var annotation : node.getAnnotations()) {
                String name = annotation.getNameAsString();
                if (!name.contains(".") && unit.getImports().stream().anyMatch(i ->
                        i.getNameAsString().equals(GraphBuilder.WEB + name)
                        || (i.isAsterisk() && (i.getNameAsString() + ".").equals(GraphBuilder.WEB)))) {
                    graph.annotation(method, GraphBuilder.WEB + name);
                } else {
                    graph.annotation(method, name);
                }
            }
        } catch (RuntimeException e) {
            problem(node, "Unresolved declaration " + node.getNameAsString());
        }
    }

    private void invocation(Node node) {
        Node parent = node.getParentNode().orElse(null);
        while (parent != null && !(parent instanceof CallableDeclaration<?>)) {
            if (parent instanceof LambdaExpr) return;
            if (parent instanceof TypeDeclaration<?> || parent instanceof BodyDeclaration<?>) break;
            parent = parent.getParentNode().orElse(null);
        }
        var caller = callers.get(parent);
        if (caller == null) {
            problem(node, "Missing caller");
            return;
        }
        try {
            ResolvedMethodLikeDeclaration target = switch (node) {
                case MethodCallExpr call -> call.resolve();
                case ObjectCreationExpr creation -> creation.resolve();
                case ExplicitConstructorInvocationStmt constructor -> constructor.resolve();
                default -> throw new IllegalArgumentException();
            };
            graph.calls.add(new Call(caller, id(target), line(node)));
        } catch (RuntimeException e) {
            problem(node, "Unresolved invocation");
        }
    }

    private Method id(ResolvedMethodLikeDeclaration declaration) {
        var parameters = new ArrayList<String>();
        for (int i = 0; i < declaration.getNumberOfParams(); i++) {
            var p = declaration.getParam(i);
            var type = p.getType().erasure();
            parameters.add(type.describe() + (p.isVariadic() && !type.isArray() ? "[]" : ""));
        }
        return new Method(declaration.declaringType().getQualifiedName(),
                declaration instanceof ResolvedConstructorDeclaration ? "<init>" : declaration.getName(), parameters);
    }

    private int line(Node node) {
        return node.getBegin().map(p -> p.line).orElse(-1);
    }

    private void problem(Node node, String message) {
        String file = node.findCompilationUnit().flatMap(CompilationUnit::getStorage)
                .map(s -> s.getFileName()).orElse("unknown");
        graph.diagnostics.add(message + " at " + file + ":" + line(node));
    }
}
