package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.DnsRecordType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DnsRecordEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiShellEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UrlEntity;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Domains and their DNS records: what a provider would refuse, or accept and break the mail or a site with. */
public final class DnsRules {

    private static final String DOMAIN = "(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]*[a-z0-9]";
    private static final String HOST = "(?:[a-z0-9_](?:[a-z0-9_-]{0,61}[a-z0-9_])?\\.)+[a-z][a-z0-9-]*[a-z0-9]\\.?";
    private static final Set<DnsRecordType> ADDRESSES = Set.of(DnsRecordType.A, DnsRecordType.AAAA, DnsRecordType.CNAME);

    private DnsRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        var domains = all(elements, DomainEntity.class);
        var hosts = hosts(elements);
        var names = new HashSet<String>();
        for (var domain : domains) {
            var name = lower(domain.name());
            if (!name.matches(DOMAIN)) {
                findings.add(finding("dns-domain-name", LintSeverity.ERROR, domain, "'" + domain.name() + "' is not a domain (acme.com)."));
                continue;
            }
            if (!names.add(name)) {
                findings.add(finding("dns-domain-name", LintSeverity.ERROR, domain, name + " is declared twice."));
            }
            var byName = new HashMap<String, List<DnsRecordEntity>>();
            for (var r : domain.records()) {
                var where = absolute(r.name(), name);
                byName.computeIfAbsent(where, k -> new ArrayList<>()).add(r);
                problemOf(r).ifPresent(p -> findings.add(finding("dns-record-value", LintSeverity.ERROR, domain, "Record " + where + ": " + p)));
                if (r.type() != null && ADDRESSES.contains(r.type()) && hosts.contains(where)) {
                    findings.add(finding("dns-record-deployed", LintSeverity.ERROR, domain, where
                            + " is an address of the system, and the deploy points it: the record would fight with it."));
                }
            }
            byName.forEach((where, records) -> {
                if (records.stream().anyMatch(r -> r.type() == DnsRecordType.CNAME)) {
                    if (where.equals(name)) {
                        findings.add(finding("dns-cname", LintSeverity.ERROR, domain, "A domain itself cannot be a CNAME: use the address (A), or a name such as www."));
                    } else if (records.size() > 1) {
                        findings.add(finding("dns-cname", LintSeverity.ERROR, domain, where + " is a CNAME: it admits no other record."));
                    }
                }
                for (var only : List.of("v=spf1", "v=dmarc1")) {
                    if (records.stream().filter(r -> r.type() == DnsRecordType.TXT && lower(r.value()).startsWith(only)).count() > 1) {
                        findings.add(finding("dns-duplicate-policy", LintSeverity.ERROR, domain, where + " declares two "
                                + (only.equals("v=spf1") ? "SPF" : "DMARC") + " records: mail servers ignore both. Join them in one."));
                    }
                }
            });
        }
        if (!domains.isEmpty()) {
            for (var host : hosts) {
                if (domains.stream().map(d -> lower(d.name())).noneMatch(d -> host.equals(d) || host.endsWith("." + d))) {
                    findings.add(new LintFinding("dns-undeclared-domain", LintSeverity.WARNING, "Url", host, host,
                            "It is in none of the model's domains."));
                }
            }
        }
        return findings;
    }

    private static java.util.Optional<String> problemOf(DnsRecordEntity r) {
        if (r.type() == null || r.value() == null || r.value().isBlank()) return java.util.Optional.of("it needs a type and a value.");
        var value = r.value().trim();
        var problem = switch (r.type()) {
            case A -> value.matches("((25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(?!$)|$)){4}") ? null : "'" + value + "' is not an IPv4 address.";
            case AAAA -> value.matches("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*") ? null : "'" + value + "' is not an IPv6 address.";
            case CNAME -> lower(value).matches(HOST) ? null : "'" + value + "' is not a host name.";
            case MX -> lower(value).matches("\\d{1,5}\\s+" + HOST) ? null : "an MX is a priority and a host (10 mail.acme.com), not '" + value + "'.";
            case TXT -> null;
        };
        return java.util.Optional.ofNullable(problem);
    }

    /** Where the model says the system is reached; this machine and bare names aside. */
    private static Set<String> hosts(Collection<?> elements) {
        var hosts = new LinkedHashSet<String>();
        all(elements, UrlEntity.class).forEach(u -> add(hosts, u.url() != null && !u.url().isBlank() ? u.url() : u.name()));
        all(elements, UiShellEntity.class).forEach(s -> add(hosts, s.url()));
        all(elements, DeploymentEntity.class).stream().filter(d -> d.environments() != null)
                .flatMap(d -> d.environments().stream()).forEach(e -> add(hosts, e.ingressDomain()));
        return hosts;
    }

    private static void add(Set<String> hosts, String address) {
        if (address == null || address.isBlank()) return;
        try {
            var host = URI.create(address.contains("://") ? address.trim() : "https://" + address.trim()).getHost();
            if (host != null && lower(host).matches(DOMAIN) && !host.endsWith(".local")) hosts.add(lower(host));
        } catch (IllegalArgumentException notAnAddress) {
            // a name, not an address
        }
    }

    private static String absolute(String name, String domain) {
        var n = lower(name).replaceAll("\\.$", "");
        return n.isEmpty() || n.equals("@") || n.equals(domain) ? domain : n.endsWith("." + domain) ? n : n + "." + domain;
    }

    private static String lower(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }

    private static LintFinding finding(String rule, LintSeverity severity, DomainEntity domain, String message) {
        return new LintFinding(rule, severity, "Domain", domain.id(), domain.name(), message);
    }

    private static <T> List<T> all(Collection<?> elements, Class<T> type) {
        return elements.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
