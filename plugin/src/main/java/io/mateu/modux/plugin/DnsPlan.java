package io.mateu.modux.plugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What to do in a zone so it has the records a system wants. Modux is a guest in it: it adds, and it
 * changes or removes only what it added itself. What it added is written in the zone, one TXT per
 * record at {@code _modux.<zone>}, so any machine knows; a record without its mark is somebody
 * else's, even with the value the system wants.
 */
public final class DnsPlan {

    public enum What {
        /** Modux's, and as wanted. */
        KEPT,
        /** As wanted, and not modux's: it stays out of it. */
        NOT_OURS,
        ADD,
        /** Modux's, in the way of a new value. */
        REPLACED,
        /** Modux's, and nothing wants it any more. */
        LEFTOVER,
        /** Wanted, but it contradicts something modux did not create. */
        CONFLICT
    }

    /** @param against what it clashes with, or null */
    public record Step(What what, DnsRecord record, DnsRecord against, String mark) {}

    private final DnsZone zone;
    private final String owner;
    private final List<Step> steps = new ArrayList<>();
    private final List<DnsRecord> marks = new ArrayList<>();
    /** Marks of records somebody removed by hand. */
    private final List<DnsRecord> orphans = new ArrayList<>();

    private DnsPlan(DnsZone zone, String owner) {
        this.zone = zone;
        this.owner = owner;
    }

    /**
     * @param wanted what the system wants there
     * @param served names a deploy looks after: what modux has there is in use, not a leftover
     * @param all    look for leftovers too, not only at the wanted names
     */
    public static DnsPlan of(DnsZone zone, String owner, Collection<DnsRecord> wanted, Set<String> served, boolean all)
            throws IOException, InterruptedException {
        var plan = new DnsPlan(zone, owner);
        for (var r : zone.at(ledger(zone))) {
            if ("TXT".equals(r.type()) && r.value().startsWith(prefix(owner))) plan.marks.add(r);
        }
        var names = new LinkedHashSet<String>();
        wanted.forEach(r -> names.add(r.name()));
        if (all) plan.marks.forEach(m -> names.add(absolute(field(m.value(), "name"), zone.name())));
        for (var name : names) plan.at(name, wanted.stream().filter(r -> r.name().equals(name)).toList(), served.contains(name));
        return plan;
    }

    private void at(String name, List<DnsRecord> wanted, boolean served) throws IOException, InterruptedException {
        var existing = zone.at(name);
        marks.stream().filter(m -> name.equals(absolute(field(m.value(), "name"), zone.name())))
                .filter(m -> existing.stream().noneMatch(e -> mark(e).equals(m.value()))
                        && wanted.stream().noneMatch(w -> mark(w).equals(m.value()))).forEach(orphans::add);
        var ours = existing.stream().filter(e -> markOf(e).isPresent()).toList();
        var foreign = existing.stream().filter(e -> markOf(e).isEmpty() && wanted.stream().noneMatch(e::same)).toList();
        var going = new LinkedHashMap<DnsRecord, DnsRecord>();
        for (var want : wanted) {
            var there = existing.stream().filter(want::same).findFirst();
            var clash = foreign.stream().filter(want::clashesWith).findFirst();
            if (there.isPresent()) {
                steps.add(new Step(markOf(want).isPresent() ? What.KEPT : What.NOT_OURS, there.get(), null, mark(want)));
            } else if (clash.isPresent()) {
                steps.add(new Step(What.CONFLICT, want, clash.get(), null));
                continue;
            }
            var replaced = ours.stream().filter(o -> wanted.stream().noneMatch(o::same)).filter(want::clashesWith).toList();
            var stuck = replaced.stream().filter(o -> !zone.removable(o, existing)).findFirst();
            if (there.isEmpty()) {
                steps.add(stuck.map(o -> new Step(What.CONFLICT, want, o, null))
                        .orElseGet(() -> new Step(What.ADD, want, null, mark(want))));
            }
            if (stuck.isEmpty()) replaced.forEach(o -> going.put(o, want));
        }
        going.forEach((old, want) -> steps.add(new Step(What.REPLACED, old, want, mark(old))));
        // a name a deploy looks after keeps what the deploy put there
        for (var o : ours) {
            if (going.containsKey(o) || wanted.stream().anyMatch(o::same)) continue;
            if (steps.stream().anyMatch(s -> s.what() == What.CONFLICT && s.against() == o)) continue;
            if (!(served && "address".equals(o.purpose()))) steps.add(new Step(What.LEFTOVER, o, null, mark(o)));
        }
    }

    public List<Step> steps() {
        return steps;
    }

    public boolean has(What what) {
        return steps.stream().anyMatch(s -> s.what() == what);
    }

    /**
     * Does it, except what conflicts; the leftovers only when asked. A record goes in before its
     * mark and out before it: an interrupted run leaves a record modux will not touch, never a claim
     * on one it did not create.
     */
    public void apply(boolean prune) throws IOException, InterruptedException {
        var cnames = steps.stream().filter(s -> s.what() == What.ADD || s.what() == What.REPLACED)
                .filter(s -> "CNAME".equals(s.record().type())).map(s -> s.record().name()).toList();
        // a CNAME admits no neighbours, so the old one goes first; otherwise the name never stops answering
        for (var s : steps) if (s.what() == What.REPLACED && cnames.contains(s.record().name())) remove(s);
        for (var s : steps) {
            if (s.what() != What.ADD) continue;
            zone.add(s.record());
            if (marks.stream().noneMatch(m -> m.value().equals(s.mark()))) {
                zone.add(DnsRecord.of(ledger(zone), "TXT", s.mark()));
            }
        }
        for (var s : steps) if (s.what() == What.REPLACED && !cnames.contains(s.record().name())) remove(s);
        if (!prune) return;
        for (var s : steps) {
            if (s.what() != What.LEFTOVER) continue;
            if (!zone.removable(s.record(), zone.at(s.record().name()))) {
                throw new IOException(s.record() + " shares its name with records of others, and the provider can only change"
                        + " them together: remove it by hand");
            }
            remove(s);
        }
        for (var m : orphans) zone.remove(m);
    }

    private void remove(Step step) throws IOException, InterruptedException {
        zone.remove(step.record());
        for (var m : marks) if (m.value().equals(step.mark())) zone.remove(m);
    }

    // ─── the marks ───────────────────────────────────────────────────────────

    static String ledger(DnsZone zone) {
        return "_modux." + zone.name();
    }

    private static String prefix(String owner) {
        return "heritage=modux,owner=" + owner + ",";
    }

    /** The value goes as a digest: enough to know it, whatever its length. */
    private String mark(DnsRecord r) {
        return prefix(owner) + "type=" + r.type() + ",name=" + DnsProviders.relative(r.name(), zone.name())
                + ",value=" + digest(r.value(), 16);
    }

    private Optional<DnsRecord> markOf(DnsRecord r) {
        var mark = mark(r);
        return marks.stream().filter(m -> m.value().equals(mark)).findFirst();
    }

    private static String field(String mark, String key) {
        for (var part : mark.split(",")) if (part.startsWith(key + "=")) return part.substring(key.length() + 1);
        return "@";
    }

    static String absolute(String name, String domain) {
        var n = name == null || name.isBlank() ? "@" : DnsRecord.host(name);
        return n.equals("@") || n.equals(domain) ? domain : n.endsWith("." + domain) ? n : n + "." + domain;
    }

    static String digest(String text, int length) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)))
                    .substring(0, length);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
