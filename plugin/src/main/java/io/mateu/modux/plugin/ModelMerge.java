package io.mateu.modux.plugin;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Put together two versions of an element that started from the same one: by the `id` of what it holds, not by
 * lines. What cannot be known is never decided in silence: it comes back as a clash.
 *
 * <p>The editor does the same in {@code editor/src/store/merge.ts}. Both pass the cases in
 * {@code editor/src/store/__tests__/merge-cases.json}: a rule that changes in one changes in the other.
 */
final class ModelMerge {

    enum Side { MINE, THEIRS }

    /** What both sides changed. A null side removed it; {@code order}: they agree on what there is, not on the order. */
    record Clash(List<String> path, Object mine, Object theirs, boolean order) {}

    /** Lists that are executed or told in order: two new items in the same place need somebody to say which goes first. */
    private static final Set<String> SEQUENCES =
            Set.of("steps", "then", "else", "body", "actions", "sentences", "wizardSteps", "messages");

    private final Side prefer;
    private final List<Clash> clashes = new ArrayList<>();

    /** Every clash takes the value of {@code prefer}. */
    ModelMerge(Side prefer) {
        this.prefer = prefer;
    }

    List<Clash> clashes() {
        return clashes;
    }

    /** Null is what is not there. */
    Object merge(Object base, Object mine, Object theirs) {
        return merge(normalize(base), normalize(mine), normalize(theirs), List.of());
    }

    private Object merge(Object base, Object mine, Object theirs, List<String> path) {
        if (same(mine, theirs) || same(base, theirs)) return mine;
        if (same(base, mine)) return theirs;
        if (mine instanceof Map<?, ?> m && theirs instanceof Map<?, ?> t) {
            var from = base instanceof Map<?, ?> b ? b : Map.of();
            var keys = new LinkedHashSet<Object>(m.keySet());
            keys.addAll(t.keySet());
            var out = new LinkedHashMap<String, Object>();
            for (var key : keys) {
                var value = merge(from.get(key), m.get(key), t.get(key), and(path, String.valueOf(key)));
                if (value != null) out.put(String.valueOf(key), value);
            }
            return out;
        }
        if (isList(base) && isList(mine) && isList(theirs)) {
            var merged = mergeLists(byIdentity(base), byIdentity(mine), byIdentity(theirs), path);
            if (merged != null) return merged.isEmpty() ? null : merged;
        }
        clashes.add(new Clash(path, mine, theirs, false));
        return prefer == Side.MINE ? mine : theirs;
    }

    /** By identity, or null when the items have none. */
    private List<Object> mergeLists(Map<String, Object> base, Map<String, Object> mine, Map<String, Object> theirs, List<String> path) {
        if (base == null || mine == null || theirs == null) return null;
        var kinds = new LinkedHashSet<Boolean>();
        for (var side : List.of(base, mine, theirs)) for (var item : side.values()) kinds.add(item instanceof Map);
        if (kinds.size() > 1) return null;

        var result = new LinkedHashMap<String, Object>();
        var ids = new LinkedHashSet<>(mine.keySet());
        ids.addAll(theirs.keySet());
        for (var id : ids) {
            Object was = base.get(id), here = mine.get(id), there = theirs.get(id);
            var value = merge(was, here, there, and(path, nameOf(here != null ? here : there, id)));
            if (value != null) result.put(id, value);
        }

        // The order: of the side that moved things; the other side's new items go after the one they followed.
        var shared = base.keySet().stream().filter(id -> mine.containsKey(id) && theirs.containsKey(id)).toList();
        Function<Map<String, Object>, List<String>> orderIn = side -> side.keySet().stream().filter(shared::contains).toList();
        boolean myMove = !orderIn.apply(mine).equals(shared), theirMove = !orderIn.apply(theirs).equals(shared);
        boolean clash = myMove && theirMove && !orderIn.apply(mine).equals(orderIn.apply(theirs));
        var preferred = prefer == Side.MINE ? mine : theirs;
        var frame = clash ? preferred : theirMove && !myMove ? theirs : mine;
        var guest = frame == mine ? theirs : mine;
        var order = new ArrayList<>(frame.keySet().stream().filter(result::containsKey).toList());
        String previous = null;
        for (var id : guest.keySet()) {
            if (!result.containsKey(id)) continue;
            if (!order.contains(id)) {
                int gap = previous == null ? 0 : order.indexOf(previous) + 1, at = gap;
                while (at < order.size() && !guest.containsKey(order.get(at)) && !base.containsKey(order.get(at))) at++;
                if (at > gap && !path.isEmpty() && SEQUENCES.contains(path.getLast())) {
                    clash = true;
                    if (guest == preferred) at = gap;
                }
                order.add(at, id);
            }
            previous = id;
        }
        if (clash) clashes.add(new Clash(path, names(mine, result), names(theirs, result), true));
        return new ArrayList<>(order.stream().map(result::get).toList());
    }

    private static List<String> names(Map<String, Object> side, Map<String, Object> result) {
        return side.entrySet().stream().filter(e -> result.containsKey(e.getKey())).map(e -> nameOf(e.getValue(), e.getKey())).toList();
    }

    private static boolean isList(Object value) {
        return value == null || value instanceof Collection<?>;
    }

    /** The items by `id`, or by themselves when they are plain values; null if that does not tell them apart. */
    private static Map<String, Object> byIdentity(Object list) {
        var out = new LinkedHashMap<String, Object>();
        if (list == null) return out;
        for (var item : (Collection<?>) list) {
            var id = item instanceof Map<?, ?> map ? map.get("id") : item;
            if (!(id instanceof String || id instanceof Number) || out.put(String.valueOf(id), item) != null) return null;
        }
        return out;
    }

    static String nameOf(Object item, String id) {
        return item instanceof Map<?, ?> map && map.get("name") instanceof String name && !name.isEmpty() ? name : id;
    }

    private static List<String> and(List<String> path, String step) {
        var out = new ArrayList<>(path);
        out.add(step);
        return out;
    }

    /** Equal whatever the order of the fields: a file written by hand may list them differently. */
    static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y)
            return new BigDecimal(x.toString()).compareTo(new BigDecimal(y.toString())) == 0;
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y)
            return x.keySet().equals(y.keySet()) && x.keySet().stream().allMatch(k -> same(x.get(k), y.get(k)));
        if (a instanceof List<?> x && b instanceof List<?> y) {
            if (x.size() != y.size()) return false;
            for (int i = 0; i < x.size(); i++) if (!same(x.get(i), y.get(i))) return false;
            return true;
        }
        return java.util.Objects.equals(a, b);
    }

    /** Without what the model never writes: nulls, blanks, empty collections and `false`. */
    static Object normalize(Object value) {
        if (value instanceof Map<?, ?> map) {
            var out = new LinkedHashMap<String, Object>();
            map.forEach((k, v) -> {
                var clean = normalize(v);
                if (clean != null) out.put(String.valueOf(k), clean);
            });
            return out.isEmpty() ? null : out;
        }
        if (value instanceof Collection<?> list) {
            var out = new ArrayList<Object>();
            for (var item : list) {
                var clean = normalize(item);
                if (clean != null) out.add(clean);
            }
            return out.isEmpty() ? null : out;
        }
        return "".equals(value) || Boolean.FALSE.equals(value) ? null : value;
    }
}
