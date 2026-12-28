package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldStereotype;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AllData;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * A {@code dateRange} field (X-09) is a value of two dates: {@code validity} is stored, shown and
 * edited as {@code validityFrom} and {@code validityTo} (both inclusive; an empty side is open). The
 * generator sees it that way through {@link #expanding(Supplier)}, a read view of the model store,
 * so every template that already handles dates handles both halves; the range itself becomes the
 * {@code DateRange} value of the aggregate, the "from ≤ to" check and the overlap queries.
 */
public final class DateRanges {

    private DateRanges() {
    }

    public static final String FROM = "From";
    public static final String TO = "To";

    /** {@code validity does not overlap [within roomTypeId, ratePlanId]}: an invariant the database answers. */
    private static final Pattern NO_OVERLAP = Pattern.compile(
            "^\\s*(\\w+)\\s+(?:does\\s+not\\s+overlap|must\\s+not\\s+overlap|no\\s+overlap)(?:\\s+within\\s+([\\w\\s,]+))?\\s*$",
            Pattern.CASE_INSENSITIVE);

    /** A no-overlap rule: the range and the fields whose equal values make two rows compete. */
    public record NoOverlap(String range, List<String> within) {}

    public static Optional<NoOverlap> noOverlap(String expression) {
        if (expression == null) return Optional.empty();
        var m = NO_OVERLAP.matcher(expression);
        if (!m.matches()) return Optional.empty();
        var within = new ArrayList<String>();
        if (m.group(2) != null) {
            for (var w : m.group(2).split("[,\\s]+")) if (!w.isBlank() && !w.equalsIgnoreCase("and")) within.add(w.trim());
        }
        return Optional.of(new NoOverlap(m.group(1), List.copyOf(within)));
    }

    public static boolean isRange(ModelFieldEntity f) {
        return f != null && f.type() == FieldDataType.dateRange
                || f != null && f.stereotype() == FieldStereotype.dateRange && f.type() != FieldDataType.date;
    }

    /** The range fields of a model, by name, as the model declares them (before the expansion). */
    public static List<ModelFieldEntity> rangesOf(ModelEntity model) {
        if (model == null || model.fields() == null) return List.of();
        return model.fields().stream().filter(DateRanges::isRange).toList();
    }

    /** The model with each range field turned into its two dates. */
    public static ModelEntity expand(ModelEntity model) {
        if (rangesOf(model).isEmpty()) return model;
        var fields = new ArrayList<ModelFieldEntity>();
        for (var f : model.fields()) {
            if (!isRange(f)) {
                fields.add(f);
                continue;
            }
            fields.add(half(f, FROM, "from"));
            fields.add(half(f, TO, "to"));
        }
        return new ModelEntity(model.id(), model.name(), fields, model.validations(), model.projectId());
    }

    private static ModelFieldEntity half(ModelFieldEntity f, String suffix, String word) {
        var label = (f.label() == null || f.label().isBlank() ? f.name() : f.label()) + " (" + word + ")";
        return new ModelFieldEntity(f.id() == null ? null : f.id() + "-" + word, f.name() + suffix, true,
                FieldDataType.date, f.modelId(), false, null, f.validations(), f.piiClassification(),
                f.anonymizationStrategy(), label, f.priority(), false, null, null, false, null,
                f.readOnly(), f.systemValue());
    }

    /** A read view of the store in which every model's range fields are already two dates. */
    public static ModelStore expanding(Supplier<ModelStore> store) {
        return new ModelStore() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> Optional<T> findById(String id, Class<T> type) {
                var found = store.get().findById(id, type);
                return type == ModelEntity.class ? found.map(m -> (T) expand((ModelEntity) m)) : found;
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T> List<T> findAllOfType(Class<T> type) {
                var all = store.get().findAllOfType(type);
                return type == ModelEntity.class ? all.stream().map(m -> (T) expand((ModelEntity) m)).toList() : all;
            }

            @Override
            public Collection<Object> allElements() {
                return store.get().allElements().stream()
                        .map(e -> e instanceof ModelEntity m ? (Object) expand(m) : e).toList();
            }

            @Override public void save(Identifiable element) { store.get().save(element); }
            @Override public void putTransient(Identifiable element) { store.get().putTransient(element); }
            @Override public <T> void deleteAllById(List<String> ids, Class<T> type) { store.get().deleteAllById(ids, type); }
            @Override public AllData snapshot() { return store.get().snapshot(); }
            @Override public void replaceWith(AllData data) { store.get().replaceWith(data); }
            @Override public Path storePath() { return store.get().storePath(); }
            @Override public boolean startedFromScratch() { return store.get().startedFromScratch(); }
            @Override public void reload() { store.get().reload(); }
            @Override public void beginDerived() { store.get().beginDerived(); }
            @Override public void endDerived() { store.get().endDerived(); }
            @Override public void hideFuture() { store.get().hideFuture(); }
        };
    }
}
