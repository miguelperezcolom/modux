package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.DnsRecordType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DnsRecordEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UrlEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DnsRulesTest {

    static DomainEntity acme(DnsRecordEntity... records) {
        return new DomainEntity("dom", "acme.com", null, null, List.of(records), null);
    }

    static DnsRecordEntity record(String name, DnsRecordType type, String value) {
        return new DnsRecordEntity(name, type, value, null);
    }

    static UrlEntity url(String url) {
        return UrlEntity.builder().id("u").name("site").url(url).build();
    }

    static List<String> rules(Object... elements) {
        return DnsRules.check(List.of(elements)).stream().map(LintFinding::ruleId).toList();
    }

    @Test
    void theMailOfADomainIsFine() {
        assertThat(rules(acme(record("@", DnsRecordType.MX, "10 mail.acme.com"), record("mail", DnsRecordType.A, "192.0.2.7"),
                record(null, DnsRecordType.TXT, "v=spf1 mx ~all"), record("@", DnsRecordType.TXT, "site-verification=1"),
                record("_dmarc", DnsRecordType.TXT, "v=DMARC1; p=none"), record("s1._domainkey", DnsRecordType.CNAME, "s1.domainkey.example.net")),
                url("https://shop.acme.com"))).isEmpty();
    }

    @Test
    void valuesAProviderWouldRefuse() {
        assertThat(rules(acme(record("@", DnsRecordType.MX, "mail.acme.com"), record("a", DnsRecordType.A, "300.1.1.1"),
                record("b", DnsRecordType.CNAME, "not a host"), record("c", DnsRecordType.TXT, " "))))
                .containsOnly("dns-record-value").hasSize(4);
        assertThat(rules(new DomainEntity("d", "acme", null, null, null, null))).containsExactly("dns-domain-name");
    }

    @Test
    void recordsThatBreakEachOther() {
        assertThat(rules(acme(record("@", DnsRecordType.CNAME, "x.example.net")))).containsExactly("dns-cname");
        assertThat(rules(acme(record("www", DnsRecordType.CNAME, "x.example.net"), record("www.acme.com", DnsRecordType.TXT, "t"))))
                .containsExactly("dns-cname");
        assertThat(rules(acme(record("@", DnsRecordType.TXT, "v=spf1 mx ~all"), record("@", DnsRecordType.TXT, "v=spf1 a ~all"))))
                .containsExactly("dns-duplicate-policy");
    }

    @Test
    void theAddressesOfTheSystemBelongToItsDomains() {
        assertThat(rules(acme(record("shop", DnsRecordType.A, "192.0.2.7")), url("https://shop.acme.com"))).containsExactly("dns-record-deployed");
        assertThat(rules(acme(), url("https://shop.other.com"))).containsExactly("dns-undeclared-domain");
        assertThat(rules(acme(), url("http://localhost:8080"))).isEmpty();
        // without domains in the model there is nothing to belong to
        assertThat(rules(url("https://shop.other.com"))).isEmpty();
    }
}
