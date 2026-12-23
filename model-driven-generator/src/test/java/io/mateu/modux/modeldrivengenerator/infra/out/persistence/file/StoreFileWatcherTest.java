package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.GranularYamlStorageFormat;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.MonolithicYamlStorageFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Somebody else writes the store while a generation holds in memory what it derived from it. */
class StoreFileWatcherTest {

    @Test
    void a_change_from_outside_waits_for_the_generation_to_end(@TempDir Path dir) throws Exception {
        var file = dir.resolve("store.yaml");
        Files.writeString(file, "enums:\n- {id: \"one\", name: \"One\"}\n");
        var repository = new CommonFileRepository(new MonolithicYamlStorageFormat(), new GranularYamlStorageFormat(),
                new ModelJsonSchemaGenerator());
        repository.loadFrom(file.toString());
        var watcher = new StoreFileWatcher(repository);
        watcher.start();
        try {
            Thread.sleep(2000); // the watch is in place, and what is written is no longer taken for its own
            repository.beginDerived();
            repository.putTransient(new ModelEntity("derived", "Derived", java.util.List.of(), java.util.List.of(), null));
            Files.writeString(file, "enums:\n- {id: \"two\", name: \"Two\"}\n");
            Thread.sleep(1500);
            assertTrue(repository.findById("derived", ModelEntity.class).isPresent(), "what the generation derived is still there");
            assertTrue(repository.findById("two", EnumEntity.class).isEmpty());

            repository.endDerived();
            assertTrue(soon(() -> repository.findById("two", EnumEntity.class).isPresent()), "and the change is read when it ends");
        } finally {
            watcher.stop();
        }
    }

    private static boolean soon(BooleanSupplier what) throws InterruptedException {
        var end = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < end) {
            if (what.getAsBoolean()) return true;
            Thread.sleep(50);
        }
        return false;
    }
}
