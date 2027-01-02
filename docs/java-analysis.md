# Phase 3 — Java call graphs

Inject the Spring service `JavaAnalyzer` or instantiate it directly. Each invocation creates fresh analysis state. Use one source root or compiled output directory per call.

```java
var analyzer = new JavaAnalyzer();
var source = analyzer.analyzeSources(Path.of("src/main/java"), List.of());
var binary = analyzer.analyzeBytecode(Path.of("target/classes"));
for (var call : source.calls()) {
    System.out.printf("%s -> %s (line %d)%n", call.caller(), call.target(), call.line());
}
```

JavaParser indexes named project types before resolving declarations and calls. The second argument takes explicit trusted dependency JAR paths. An empty list still allows project and JDK resolution. Provide the actual compile classpath for external APIs. Phase 1 resolves POM metadata and does not supply JARs.

ASM reads existing class files as data. It never invokes a compiler, class initializer or project build. Prefer bytecode for compiler-generated methods, initialization code and erased JVM signatures when the output is known to match the revision. Source and compiled snapshots stay separate because stale output can introduce incorrect edges.

## Graph semantics

- Classes and declared methods belong to the input. Calls are directed, retain repeated sites and can target external methods. A line of -1 means no line information.
- Identity uses the qualified owner, method name and ordered erased parameter types. Constructors use `<init>`. Nested owners use dots. Return-type-only JVM variants such as covariant bridges can collapse. Synthetic constructor arguments and anonymous classes may differ across modes.
- Entry candidates include public static void main(String[]) and methods annotated with Spring MVC RequestMapping, GetMapping, PostMapping, PutMapping, PatchMapping or DeleteMapping. The source reader checks imports or fully qualified annotation names. These are candidates without proof of Spring registration. Custom annotations, inherited mappings, framework callbacks and other launch mechanisms can be missed.
- Diagnostics identify skipped files, missing symbols, deferred bodies, unresolved dynamic instructions and missing entry points. Read them before consuming the graph. Even zero diagnostics cannot establish completeness.

## Limits and safe operation

Calls use the statically selected declaration or bytecode instruction owner. Runtime virtual dispatch and interface implementations can differ. Reflection, proxies, dependency injection, native code, runtime loading and generated code can add unseen paths. Source initialization, implicit constructors, compact record constructors, method references and lambdas are incompletely modeled. ASM records ordinary method instructions and flags invokedynamic, including some compiler-generated string operations. No callback edge is inferred from creation of a lambda.

Use immutable input snapshots in an isolated worker with memory, CPU and file limits for untrusted projects. The readers skip symbolic links during directory traversal. Do not build an untrusted checkout to obtain bytecode. Dependency JARs are explicit trusted inputs. No project code execution or OSV requests are required for analysis.

Run `./mvnw test` with JDK 21. The test fixture has a failing static initializer to detect accidental initialization. Tests compare both readers, check overloads and recursion, and exercise missing classes, malformed files and trusted JAR resolution.
