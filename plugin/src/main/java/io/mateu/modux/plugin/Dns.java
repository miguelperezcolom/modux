package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import io.mateu.modux.plugin.DnsPlan.What;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The records the model's domains declare (mail, verifications…) against what their providers have.
 * It says what it would do, and does it when asked.
 */
public class Dns {

    private final Consumer<String> log;
    private final Function<String, DnsProviders.DnsProvider> providers;

    public Dns(Consumer<String> log, Function<String, DnsProviders.DnsProvider> providers) {
        this.log = log;
        this.providers = providers;
    }

    /** @return false when something could not be done because of a record that is not modux's */
    public boolean run(JsonNode targets, boolean apply, boolean prune) throws IOException, InterruptedException {
        var domains = targets.path("domains");
        if (domains.isEmpty()) {
            log.accept("Modux: the model declares no domains");
            return true;
        }
        var hosts = new TreeSet<String>();
        targets.path("targets").forEach(t -> t.path("hosts").forEach(h -> hosts.add(DnsRecord.host(h.asText()))));

        // two domains may live in one zone (acme.com, apps.acme.com): they are looked at together
        var zones = new LinkedHashMap<String, DnsZone>();
        var wanted = new LinkedHashMap<String, List<DnsRecord>>();
        for (var domain : domains) {
            var name = DnsRecord.host(domain.path("name").asText());
            var records = new ArrayList<DnsRecord>();
            for (var r : domain.path("records")) {
                records.add(DnsRecord.of(DnsPlan.absolute(r.path("name").asText("@"), name), r.path("type").asText(), r.path("value").asText()));
            }
            var provider = domain.path("provider").asText("");
            if (provider.isBlank()) {
                log.accept("Modux: " + name + " names no provider. Its records, to create by hand:");
                records.forEach(r -> log.accept("Modux:     " + r));
                continue;
            }
            var zone = providers.apply(provider).zoneOf(name);
            var key = provider.toUpperCase() + " " + zone.name();
            zones.putIfAbsent(key, zone);
            wanted.computeIfAbsent(key, k -> new ArrayList<>()).addAll(records);
        }

        var plans = new ArrayList<DnsPlan>();
        for (var e : zones.entrySet()) {
            var plan = DnsPlan.of(e.getValue(), ownerOf(targets), wanted.get(e.getKey()), hosts, true);
            log.accept("Modux: " + e.getValue().name() + " (" + e.getKey().split(" ")[0] + ")");
            for (var s : plan.steps()) log.accept("Modux:   " + line(s, prune));
            if (plan.steps().isEmpty()) log.accept("Modux:   nothing declared, nothing of modux's left over");
            plans.add(plan);
        }

        var pending = plans.stream().anyMatch(p -> p.has(What.ADD) || p.has(What.REPLACED) || prune && p.has(What.LEFTOVER));
        var conflicts = plans.stream().anyMatch(p -> p.has(What.CONFLICT));
        // mail records make sense together: a zone with a conflict is not left half done
        if (apply) {
            for (var p : plans) if (!p.has(What.CONFLICT)) p.apply(prune);
            log.accept("Modux: " + (conflicts ? "the domains with conflicts were left as they were" : pending ? "done" : "nothing to do"));
        } else if (pending) {
            log.accept("Modux: nothing has been changed. To do it: mvn modux:dns -Dmodux.apply" + (prune ? " -Dmodux.prune" : ""));
        }
        if (!prune && plans.stream().anyMatch(p -> p.has(What.LEFTOVER))) {
            log.accept("Modux: the left over records were created by modux and nothing declares them. To remove them, add -Dmodux.prune");
        }
        return !conflicts;
    }

    private static String line(DnsPlan.Step s, boolean prune) {
        return switch (s.what()) {
            case KEPT -> "=  " + s.record();
            case NOT_OURS -> "=  " + s.record() + "   (not created by modux: left alone)";
            case ADD -> "+  " + s.record();
            case REPLACED -> "-  " + s.record() + "   (modux's, replaced)";
            case LEFTOVER -> (prune ? "-  " : "?  ") + s.record() + "   (modux's, left over)";
            case CONFLICT -> "!  " + s.record() + "   CONFLICT with «" + s.against() + "», which modux "
                    + "does not touch: change it by hand, or take the record out of the model";
        };
    }

    /** Who the marks belong to: this system, wherever it is deployed from. */
    static String ownerOf(JsonNode targets) {
        var owner = targets.path("dnsOwner").asText("");
        return owner.isBlank() ? DnsPlan.digest(targets.path("project").asText(), 12) : owner;
    }

    /** The environment's own provider or, without one, that of the closest declared domain. */
    static Optional<String> providerOf(String host, JsonNode targets, JsonNode target) {
        var own = target.path("dnsProvider").asText("");
        if (!own.isBlank()) return Optional.of(own);
        for (var candidate : DnsProviders.candidateZones(DnsRecord.host(host))) {
            for (var d : targets.path("domains")) {
                if (candidate.equals(DnsRecord.host(d.path("name").asText())) && !d.path("provider").asText("").isBlank()) {
                    return Optional.of(d.path("provider").asText());
                }
            }
        }
        return Optional.empty();
    }
}
