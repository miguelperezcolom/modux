package io.mateu.modux.modeldrivengenerator.application.usecases.model;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * What is planned and not there yet ({@code state: FUTURE}, docs/design/element-state.md): which
 * elements those are, what of today needs one of them, and the model without them, which is the
 * one everything is generated from.
 *
 * <p>Besides what says so itself, it is of the future: what is inside something that is; what only
 * joins two things, when one of them is (a relation, a trigger, a subscription); and the data only
 * they use. When in doubt an element is of today: if it cannot work without what is planned, that
 * is an error somebody reads, never something that silently disappears from the code.
 */
public final class FutureElements {

    /** Something of today that cannot work without something planned. */
    public record Need(String elementType, String elementId, String elementName, String field, String futureId, String futureName) {}

    /** Fields that say what an element is inside of. */
    private static final Set<String> OWNER = Set.of("boundedContextId", "ownerBoundedContextId", "parentAggregateId",
            "parentSystemId", "parentExternalSystemId", "publishedByExternalSystemId");

    /** They say what is run or shown by whom: a planned service takes them along. */
    private static final Set<Class<?>> SERVED = Set.of(UiAdapterEntity.class, GatewayEntity.class);

    /** They are nothing but the link between two others. */
    private static final Set<Class<?>> LINKS = Set.of(ScheduledTriggerEntity.class, ContextMapRelationEntity.class,
            ArchimateRelationEntity.class, FlowEntity.class, NotificationEntity.class, ModelMappingEntity.class, ProjectionEntity.class);

    /** A list of independent entries: the planned ones are left out, and with none left there is nothing. */
    private static final Set<Class<?>> ENTRIES = Set.of(SubscriptionEntity.class, ProjectionEntity.class);

    /** They tell about the others; nothing works or fails because of them. */
    private static final Set<Class<?>> DOCUMENTS = Set.of(DecisionEntity.class, ViewEntity.class, DiagramEntity.class,
            NoteEntity.class, AreaEntity.class, RequirementEntity.class, FunctionalAnalysisEntity.class, HlaEntity.class,
            WorkshopEntity.class, StoryEntity.class, InteractionEntity.class, SolutionEntity.class,
            ArchimateElementEntity.class, CustomCodeEntity.class);

    /** They list others, as an index or a permission does: what is planned is left out of the list. */
    private static final Set<Class<?>> LISTS = Set.of(ProjectEntity.class, DeploymentEntity.class, ServiceEntity.class,
            BoundedContextEntity.class, ModuleEntity.class, UiEntity.class, UiShellEntity.class, RoleEntity.class,
            AiAgentEntity.class, McpGatewayEntity.class, UiAdapterEntity.class);

    /** Data and pieces with no life of their own: planned when only planned elements use them. */
    private static final Set<Class<?>> PIECES = Set.of(ModelEntity.class, EnumEntity.class, ModelMappingEntity.class,
            TransformationEntity.class, ValueObjectEntity.class, ComponentEntity.class, ButtonGroupEntity.class);

    private final List<Object> elements;
    private final Set<String> ids = new HashSet<>();

    public FutureElements(Collection<?> elements) {
        this.elements = List.copyOf(elements);
        this.elements.stream().filter(FutureElements::saysSo).forEach(e -> ids.add(idOf(e)));
        if (ids.isEmpty()) return;
        // what is inside, what joins and what only they use, until nothing else follows
        for (var before = -1; before != ids.size(); ) {
            before = ids.size();
            for (var e : this.elements) {
                if (!isFuture(e) && follows(e)) ids.add(idOf(e));
                if (isFuture(e)) ids.addAll(inside(e));
            }
            onlyTheirs();
        }
    }

    public boolean any() {
        return !ids.isEmpty();
    }

    public boolean isFuture(Object element) {
        return ids.contains(idOf(element));
    }

    public boolean isFutureId(String id) {
        return ids.contains(id);
    }

    /** What a context holds. */
    static List<String> inside(Object element) {
        return !(element instanceof BoundedContextEntity) ? List.of() : CatalogReflection.references(element).stream()
                .filter(r -> !r.path().contains(".") && r.path().endsWith("Ids") && !r.path().equals("decisionIds"))
                .map(CatalogReflection.Reference::id).toList();
    }

    static boolean ownedBy(Object element, Set<String> ids) {
        return OWNER.stream().anyMatch(f -> read(element, f) instanceof String id && ids.contains(id));
    }

    /** They only tell about the others, or list them: that is not using them. */
    static boolean onlyMentions(Object element, String field) {
        return DOCUMENTS.contains(element.getClass()) || LISTS.contains(element.getClass()) && !field.contains(".") && field.endsWith("Ids");
    }

    private static boolean saysSo(Object element) {
        return read(element, "state") == ElementState.FUTURE;
    }

    private boolean follows(Object e) {
        for (var c : e.getClass().getRecordComponents()) {
            if (!(read(e, c.getName()) instanceof String id) || !ids.contains(id)) continue;
            var name = c.getName();
            if (OWNER.contains(name) || "serviceId".equals(name) && SERVED.contains(e.getClass())
                    || LINKS.contains(e.getClass()) && CatalogReflection.isReferenceField(name)) return true;
        }
        if (!ENTRIES.contains(e.getClass())) return false;
        var left = without(e);
        return left != e && entries(e) > 0 && entries(left) == 0;
    }

    private static int entries(Object e) {
        var n = 0;
        for (var c : e.getClass().getRecordComponents()) if (read(e, c.getName()) instanceof List<?> l) n += (int) l.stream().filter(x -> x instanceof Record).count();
        return n;
    }

    /** A piece planned elements use, and nothing of today mentions, by its id or by its name. */
    private void onlyTheirs() {
        var used = new HashSet<String>();
        var mentioned = new java.util.HashMap<String, Integer>();
        var own = new java.util.IdentityHashMap<Object, Set<String>>();
        for (var e : elements) {
            if (DOCUMENTS.contains(e.getClass())) continue;
            if (isFuture(e)) {
                CatalogReflection.references(e).forEach(r -> used.add(r.id()));
                continue;
            }
            var words = new HashSet<String>();
            words(e, LISTS.contains(e.getClass()), true, words);
            words.forEach(w -> mentioned.merge(w, 1, Integer::sum));
            if (PIECES.contains(e.getClass())) own.put(e, words);
        }
        own.forEach((e, words) -> {
            var id = idOf(e);
            var name = read(e, "name") instanceof String n ? n : id;
            if (used.contains(id) && mentionedElsewhere(mentioned, words, id) == 0 && mentionedElsewhere(mentioned, words, name) == 0) ids.add(id);
        });
    }

    private static int mentionedElsewhere(Map<String, Integer> mentioned, Set<String> own, String word) {
        return mentioned.getOrDefault(word, 0) - (own.contains(word) ? 1 : 0);
    }

    /** Every text in an element, whole and by words; the lists of what others there are do not count. */
    private static void words(Object node, boolean lists, boolean top, Set<String> out) {
        if (node instanceof String s) {
            out.add(s);
            for (var w : s.split("[^\\p{L}\\p{N}_-]+")) out.add(w);
        } else if (node instanceof Collection<?> l) {
            l.forEach(x -> words(x, lists, false, out));
        } else if (node instanceof Map<?, ?> m) {
            m.values().forEach(x -> words(x, lists, false, out));
        } else if (node instanceof Record) {
            for (var c : node.getClass().getRecordComponents()) {
                if (top && lists && c.getName().endsWith("Ids")) continue;
                words(read(node, c.getName()), lists, false, out);
            }
        }
    }

    /** Something planned, for a document to tell. */
    public record Planned(String type, String id, String name, String description) {}

    /** What a person planned, by type and name; the data and the links that follow are not told. */
    public List<Planned> planned() {
        return told(elements.stream().filter(this::isFuture).toList());
    }

    static List<Planned> told(List<Object> elements) {
        return elements.stream()
                .filter(e -> java.util.Arrays.stream(e.getClass().getRecordComponents()).anyMatch(c -> c.getType() == ElementState.class))
                .map(e -> new Planned(e.getClass().getSimpleName().replaceFirst("Entity$", "").replaceAll("(?<=[a-z])(?=[A-Z])", " ").toLowerCase(java.util.Locale.ROOT),
                        idOf(e), read(e, "name") instanceof String n && !n.isBlank() ? n : idOf(e), read(e, "description") instanceof String d && !d.isBlank() ? d : null))
                .sorted(java.util.Comparator.comparing(Planned::type).thenComparing(Planned::name))
                .toList();
    }

    /** What of today cannot work without something planned. */
    public List<Need> needs() {
        var out = new LinkedHashMap<String, Need>();
        if (ids.isEmpty()) return List.of();
        var names = new java.util.HashMap<String, String>();
        elements.forEach(e -> names.put(idOf(e), read(e, "name") instanceof String n && !n.isBlank() ? n : idOf(e)));
        for (var e : elements) {
            if (isFuture(e) || DOCUMENTS.contains(e.getClass())) continue;
            for (var r : CatalogReflection.references(without(e))) {
                if (ids.contains(r.id())) out.putIfAbsent(idOf(e) + " " + r.id(), new Need(e.getClass().getSimpleName(), idOf(e),
                        names.get(idOf(e)), r.path(), r.id(), names.getOrDefault(r.id(), r.id())));
            }
        }
        return List.copyOf(out.values());
    }

    /** The model of today: what is generated. */
    public static AllData today(AllData data) {
        var all = new ArrayList<>();
        for (var c : AllData.class.getRecordComponents()) if (read(data, c.getName()) instanceof List<?> l) all.addAll(l);
        var future = new FutureElements(all);
        if (!future.any()) return data;
        return rebuilt(data, c -> read(data, c.getName()) instanceof List<?> l
                ? l.stream().filter(e -> !future.isFuture(e)).map(future::without).toList() : null);
    }

    /** The element without the planned ones in what it lists; itself when it lists none. */
    private Object without(Object e) {
        var type = e.getClass();
        var documents = DOCUMENTS.contains(type);
        return LISTS.contains(type) || documents || ENTRIES.contains(type) ? pruned(e, documents) : e;
    }

    private Object pruned(Object node, boolean documents) {
        return rebuilt(node, c -> {
            var value = read(node, c.getName());
            if (value instanceof String s) return documents && CatalogReflection.isReferenceField(c.getName()) && ids.contains(s) ? null : s;
            if (!(value instanceof List<?> list)) return value;
            var left = list.stream()
                    .filter(x -> !(x instanceof String s && c.getName().endsWith("Ids") && ids.contains(s)))
                    .filter(x -> !(x instanceof Record r && pointsAtOne(r)))
                    .map(x -> x instanceof Record && x.getClass().getPackageName().startsWith("io.mateu.modux") ? pruned(x, documents) : x)
                    .toList();
            return left.equals(list) ? list : left;
        });
    }

    private boolean pointsAtOne(Record item) {
        for (var c : item.getClass().getRecordComponents()) {
            if (CatalogReflection.isReferenceField(c.getName()) && read(item, c.getName()) instanceof String s && ids.contains(s)) return true;
        }
        return false;
    }

    /** The record with other values; the same one when they all are as they were. */
    @SuppressWarnings("unchecked")
    private static <T> T rebuilt(T of, java.util.function.Function<RecordComponent, Object> value) {
        var components = of.getClass().getRecordComponents();
        var values = new Object[components.length];
        var types = new Class<?>[components.length];
        var same = true;
        for (var i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            values[i] = value.apply(components[i]);
            same &= Objects.equals(values[i], read(of, components[i].getName()));
        }
        if (same) return of;
        try {
            var constructor = of.getClass().getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return (T) constructor.newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not leave the planned elements out of " + of.getClass().getSimpleName(), e);
        }
    }

    static String idOf(Object element) {
        return element instanceof Identifiable i && i.id() != null ? i.id() : "";
    }

    public static Object read(Object node, String component) {
        try {
            return node.getClass().getMethod(component).invoke(node);
        } catch (NoSuchMethodException e) {
            return null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read " + component + " of " + node.getClass().getSimpleName(), e);
        }
    }
}
