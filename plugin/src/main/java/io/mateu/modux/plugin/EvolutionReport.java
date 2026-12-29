package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A run starts by replacing previous evidence. Only finish() can publish a passing result. */
final class EvolutionReport {
    enum Status { RUNNING, PASSED, SKIPPED, FAILED, BLOCKED }
    record Step(String name, Status status, String detail) {}
    record Report(int version, String runId, String level, String startedAt, String updatedAt,
                  Status status, List<Step> steps) {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private final String runId = UUID.randomUUID().toString();
    private final String startedAt = Instant.now().toString();
    private final List<Step> steps = new ArrayList<>();
    private final Path file;
    private final String level;
    private String current;
    private Status result = Status.PASSED;

    EvolutionReport(Path file, String level) throws IOException {
        this.file = file;
        this.level = level;
        start("configuration");
    }

    void start(String name) throws IOException {
        current = name;
        write(Status.RUNNING);
    }

    void pass(String detail) throws IOException { record(Status.PASSED, detail); }
    void skip(String detail) throws IOException { record(Status.SKIPPED, detail); }
    void block(String detail) throws IOException { record(Status.BLOCKED, detail); }
    void fail(String detail) throws IOException { record(Status.FAILED, detail); }

    private void record(Status status, String detail) throws IOException {
        if (status == Status.FAILED || status == Status.BLOCKED && result != Status.FAILED) result = status;
        steps.add(new Step(current, status, detail));
        current = null;
        write(Status.RUNNING);
    }

    Status finish(boolean completed) throws IOException {
        if (!completed || current != null) {
            if (current == null) current = "execution";
            fail("Step interrupted. See Maven output.");
        }
        write(result);
        return result;
    }

    private void write(Status status) throws IOException {
        var visible = new ArrayList<>(steps);
        if (current != null) visible.add(new Step(current, Status.RUNNING, ""));
        var json = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(new Report(
                1, runId, level, startedAt, Instant.now().toString(), status, visible));
        var temp = Files.createTempFile(file.getParent(), "modux-evolve-", ".tmp");
        try {
            Files.write(temp, json);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
