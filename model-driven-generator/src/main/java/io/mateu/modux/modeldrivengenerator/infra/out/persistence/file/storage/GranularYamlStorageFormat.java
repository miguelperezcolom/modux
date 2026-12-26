package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AllData;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import org.springframework.stereotype.Component;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Granular format: the model as a directory tree, one file per element, grouped by type:
 *
 * <pre>
 *   .modux/
 *   ├── aggregates/{id}.yaml
 *   ├── usecases/{id}.yaml
 *   └── …                       # one subdirectory per AllData list
 * </pre>
 *
 * Driven by reflection over {@link AllData}'s record components, so new element types are handled
 * automatically, and the directories themselves are the index — there is no manifest file to keep
 * in step (§12.3). This is the storage that makes huge models diff/merge cleanly.
 */
@Component
public class GranularYamlStorageFormat implements ModelStorageFormat {

    /** Each file as it was last read or written: what a save compares against to leave it untouched. */
    private final java.util.Map<Path, Object> asOnDisk = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public boolean handles(Path path) {
        return Files.isDirectory(path);
    }

    @Override
    @SuppressWarnings("unchecked")
    public AllData load(Path path) throws Exception {
        var reader = ModelYaml.reader();
        var components = AllData.class.getRecordComponents();
        var args = new Object[components.length];

        for (var i = 0; i < components.length; i++) {
            var component = components[i];
            var elementType = (Class<?>) ((ParameterizedType) component.getGenericType())
                    .getActualTypeArguments()[0];
            var dir = path.resolve(component.getName());
            var elements = new ArrayList<Object>();
            if (Files.isDirectory(dir)) {
                try (Stream<Path> files = Files.list(dir)) {
                    var sorted = files.filter(p -> p.getFileName().toString().endsWith(".yaml"))
                            .sorted()
                            .toList();
                    for (var file : sorted) {
                        var element = reader.readValue(file.toFile(), elementType);
                        elements.add(element);
                        asOnDisk.put(file.toAbsolutePath().normalize(), element);
                    }
                }
            }
            args[i] = elements;
        }

        var constructor = AllData.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (AllData) constructor.newInstance(args);
    }

    /** Load just the elements of one AllData list (one type) — for partial/lazy loading. */
    public List<Object> loadType(Path root, String componentName) throws Exception {
        var reader = ModelYaml.reader();
        var elements = new ArrayList<Object>();
        for (var component : AllData.class.getRecordComponents()) {
            if (!component.getName().equals(componentName)) continue;
            var elementType = (Class<?>) ((ParameterizedType) component.getGenericType())
                    .getActualTypeArguments()[0];
            var dir = root.resolve(componentName);
            if (Files.isDirectory(dir)) {
                try (Stream<Path> files = Files.list(dir)) {
                    for (var file : files.filter(p -> p.getFileName().toString().endsWith(".yaml")).sorted().toList()) {
                        elements.add(reader.readValue(file.toFile(), elementType));
                    }
                }
            }
        }
        return elements;
    }

    /** Locate and load a single top-level element by id (scans type dirs); null if not a stored element. */
    public Object loadElement(Path root, String id) throws Exception {
        var reader = ModelYaml.reader();
        var fileName = sanitize(id) + ".yaml";
        for (var component : AllData.class.getRecordComponents()) {
            var file = root.resolve(component.getName()).resolve(fileName);
            if (Files.exists(file)) {
                var elementType = (Class<?>) ((ParameterizedType) component.getGenericType())
                        .getActualTypeArguments()[0];
                return reader.readValue(file.toFile(), elementType);
            }
        }
        return null;
    }

    @Override
    public void save(Path path, AllData data) throws Exception {
        var writer = ModelYaml.writer();
        Files.createDirectories(path);

        for (RecordComponent component : AllData.class.getRecordComponents()) {
            var list = (List<?>) component.getAccessor().invoke(data);
            var dir = path.resolve(component.getName());

            // only what changed is written: a file whose element is the same as when it was read keeps
            // its comments and its hand layout (a re-import touches the elements it brings, no more)
            var written = new java.util.HashSet<Path>();
            if (list != null && !list.isEmpty()) {
                Files.createDirectories(dir);
                for (var element : list) {
                    var id = element instanceof Identifiable identifiable ? identifiable.id() : null;
                    var fileName = (id != null && !id.isBlank() ? sanitize(id) : "element") + ".yaml";
                    var file = dir.resolve(fileName).toAbsolutePath().normalize();
                    written.add(file);
                    if (Files.exists(file) && element.equals(asOnDisk.get(file))) continue;
                    Files.writeString(file, writer.writeValueAsString(element));
                    asOnDisk.put(file, element);
                }
            }
            // removed elements don't linger as orphan files
            if (Files.isDirectory(dir)) {
                try (Stream<Path> existing = Files.list(dir)) {
                    for (var p : existing.filter(p -> p.getFileName().toString().endsWith(".yaml")).toList()) {
                        var file = p.toAbsolutePath().normalize();
                        if (!written.contains(file)) {
                            Files.delete(p);
                            asOnDisk.remove(file);
                        }
                    }
                }
            }
        }
        // No index file: the buckets are the directories, discovered on load (§12.3). Keeping a
        // counts manifest in step would be one more thing to get wrong, for a number `Files.list`
        // already gives.
    }

    @Override
    public Path dataDir(Path path) {
        return path.toAbsolutePath().normalize();
    }

    private String sanitize(String id) {
        return id.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
