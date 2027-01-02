package com.blastradius.scan;

import com.blastradius.analysis.CallGraph;
import com.blastradius.analysis.JavaAnalyzer;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Component
public class IncrementalSources {
    public record Result(CallGraph graph, boolean reused) {}
    private record Entry(String fingerprint, CallGraph graph) {}

    private final JavaAnalyzer analyzer;
    private final LinkedHashMap<Path, Entry> cache = new LinkedHashMap<>(16, 0.75f, true);

    public IncrementalSources(JavaAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    // The analyzer resolves across compilation units, so invalidate the whole graph on any edit.
    public synchronized Result read(Path source) throws IOException {
        if (!Files.isDirectory(source) || !source.toRealPath().equals(source)) {
            cache.remove(source);
            return new Result(new CallGraph(Set.of(), Set.of(), Set.of(), List.of(),
                    List.of("Source root unavailable")), false);
        }
        String hash = fingerprint(source);
        var hit = cache.get(source);
        if (hit != null && hit.fingerprint().equals(hash)) return new Result(hit.graph(), true);
        var graph = analyzer.analyzeSources(source, List.of());
        if (!hash.equals(fingerprint(source))) throw new IOException("Source changed during analysis");
        cache.put(source, new Entry(hash, graph));
        if (cache.size() > 8) cache.pollFirstEntry();
        return new Result(graph, false);
    }

    private String fingerprint(Path source) throws IOException {
        try (var files = Files.walk(source)) {
            var digest = MessageDigest.getInstance("SHA-256");
            var sink = new DigestOutputStream(OutputStream.nullOutputStream(), digest);
            for (var file : files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                byte[] name = source.relativize(file).toString().getBytes(StandardCharsets.UTF_8);
                digest.update(ByteBuffer.allocate(12).putInt(name.length).putLong(Files.size(file)).array());
                digest.update(name);
                Files.copy(file, sink);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
