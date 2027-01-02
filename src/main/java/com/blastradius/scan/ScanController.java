package com.blastradius.scan;

import jakarta.annotation.PreDestroy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

@RestController
@RequestMapping("/api/v1/scans")
public class ScanController {
    public record Request(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.-]{0,99}") String project,
                          @AssertTrue boolean allowOsv) {}

    private final ScanPipeline pipeline;
    private final ScanStore store;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), Thread.ofPlatform().name("scan-worker").daemon().factory());

    public ScanController(ScanPipeline pipeline, ScanStore store) {
        this.pipeline = pipeline;
        this.store = store;
    }

    @PostMapping
    public ResponseEntity<ScanStore.Summary> submit(@Valid @RequestBody Request request) {
        pipeline.project(request.project());
        var scan = store.create(request.project());
        try {
            worker.execute(() -> execute(scan));
        } catch (RejectedExecutionException e) {
            store.fail(scan.id(), "QUEUE_FULL");
            throw new ScanError(503, "QUEUE_FULL");
        }
        return ResponseEntity.accepted().location(URI.create("/api/v1/scans/" + scan.id())).body(scan);
    }

    private void execute(ScanStore.Summary scan) {
        try {
            if (store.start(scan.id())) store.finish(scan.id(), pipeline.run(scan));
        } catch (Exception e) {
            store.fail(scan.id(), "SCAN_FAILED");
        }
    }

    @GetMapping
    public List<ScanStore.Summary> history(@RequestParam(defaultValue = "0") @Min(0) int page,
                                          @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return store.history(page, size);
    }

    @GetMapping("/{id}")
    public ScanStore.Summary get(@PathVariable UUID id) {
        return store.get(id);
    }

    @GetMapping("/{id}/report")
    public JsonNode report(@PathVariable UUID id) {
        return store.report(id);
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
