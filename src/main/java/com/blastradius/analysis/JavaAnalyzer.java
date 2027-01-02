package com.blastradius.analysis;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

@Service
public class JavaAnalyzer {
    public CallGraph analyzeSources(Path sourceRoot, List<Path> trustedClasspath) throws IOException {
        var reader = new SourceReader(trustedClasspath);
        for (Path file : files(sourceRoot, ".java")) reader.parse(file);
        return reader.finish();
    }

    public CallGraph analyzeBytecode(Path classesRoot) throws IOException {
        var graph = new GraphBuilder();
        for (Path file : files(classesRoot, ".class")) {
            var reader = new BytecodeReader();
            try {
                reader.read(Files.readAllBytes(file));
                graph.classes.addAll(reader.graph.classes);
                graph.methods.addAll(reader.graph.methods);
                graph.entries.addAll(reader.graph.entries);
                graph.calls.addAll(reader.graph.calls);
                graph.diagnostics.addAll(reader.graph.diagnostics);
            } catch (RuntimeException e) {
                graph.diagnostics.add("Invalid or unsupported class: " + file.getFileName());
            }
        }
        return graph.build();
    }

    private List<Path> files(Path root, String suffix) throws IOException {
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid input root");
        try (var paths = Files.walk(root)) {
            return paths.filter(p -> p.toString().endsWith(suffix))
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
    }
}
