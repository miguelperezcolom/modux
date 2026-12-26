package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Paths through nested models in a mapping rule: {@code reservations[].roomStay.arrivalDate}. Each
 * segment is a field of the model the previous one leads to; {@code []} marks a list (read: its first
 * element; written: a list of one). Shared by the generator and the lint, so what one accepts the
 * other generates.
 */
public final class MappingPaths {

    /** One step of a path: the field's name and whether it is a list. */
    public record Segment(String name, boolean list) {}

    /** The fields a path walks, first to last: the last one is where the value is. */
    public record Resolved(List<ModelFieldEntity> fields) {
        public ModelFieldEntity leaf() {
            return fields.get(fields.size() - 1);
        }
    }

    private MappingPaths() {}

    public static List<Segment> parse(String path) {
        var segments = new ArrayList<Segment>();
        if (path == null || path.isBlank()) return segments;
        for (var raw : path.strip().split("\\.")) {
            var s = raw.strip();
            var list = s.endsWith("[]") || s.matches(".*\\[0]$");
            if (list) s = s.substring(0, s.indexOf('['));
            segments.add(new Segment(s, list));
        }
        return segments;
    }

    /** The fields {@code path} walks from {@code model}, or what is wrong with it. */
    public static Result resolve(ModelEntity model, String path, Map<String, ModelEntity> models) {
        var segments = parse(path);
        if (segments.isEmpty()) return Result.error("the path is empty");
        var fields = new ArrayList<ModelFieldEntity>();
        var current = model;
        for (int i = 0; i < segments.size(); i++) {
            var seg = segments.get(i);
            if (current == null || current.fields() == null) return Result.error("'" + seg.name() + "': there is no model to look into");
            var currentName = current.name();
            var field = current.fields().stream().filter(f -> seg.name().equals(f.name())).findFirst().orElse(null);
            if (field == null) return Result.error("'" + seg.name() + "' is not a field of " + currentName);
            fields.add(field);
            var last = i == segments.size() - 1;
            if (!last) {
                if (field.basicType() || field.modelId() == null) {
                    return Result.error("'" + seg.name() + "' is a plain value: the path cannot go into it");
                }
                current = models.get(field.modelId());
            }
        }
        return new Result(Optional.of(new Resolved(fields)), null);
    }

    public record Result(Optional<Resolved> resolved, String error) {
        static Result error(String message) {
            return new Result(Optional.empty(), message);
        }
    }

    /**
     * The Java that reads {@code path} from {@code root} without failing on a missing step:
     * {@code source.a()} for one segment, an Optional chain otherwise.
     */
    public static String read(String root, String path) {
        var segments = parse(path);
        if (segments.size() == 1 && !segments.get(0).list()) return root + "." + JavaNames.safe(segments.get(0).name()) + "()";
        var sb = new StringBuilder("java.util.Optional.ofNullable(" + root + ")");
        for (var seg : segments) {
            sb.append(".map(v -> v.").append(JavaNames.safe(seg.name())).append("())");
            if (seg.list()) sb.append(".filter(l -> !l.isEmpty()).map(l -> l.get(0))");
        }
        return sb.append(".orElse(null)").toString();
    }
}
