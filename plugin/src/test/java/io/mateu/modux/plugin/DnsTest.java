package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Modux is a guest in a zone: what it did not create stays as it was, whatever it is asked to do. */
class DnsTest {

    /** A zone in memory. */
    static class Memory implements DnsZone {
        final List<DnsRecord> records = new ArrayList<>();

        Memory with(String name, String type, String value) {
            records.add(DnsRecord.of(name, type, value));
            return this;
        }

        public String name() { return "acme.com"; }
        public List<DnsRecord> at(String name) { return records.stream().filter(r -> r.name().equals(name)).toList(); }
        public void add(DnsRecord r) { records.add(r); }
        public void remove(DnsRecord r) { assertTrue(records.remove(r), "removes only what is there: " + r); }

        /** Without modux's marks. */
        List<String> visible() {
            return records.stream().filter(r -> !r.name().startsWith("_modux.")).map(DnsRecord::toString).sorted().toList();
        }

        long marks() { return records.stream().filter(r -> r.name().equals("_modux.acme.com")).count(); }
    }

    final List<String> logs = new ArrayList<>();

    static JsonNode targets(String owner, String records) throws Exception {
        return new ObjectMapper().readTree("""
                {"project": "shop", "dnsOwner": "%s", "domains": [{"name": "acme.com", "provider": "NETLIFY", "records": [%s]}],
                 "targets": [{"name": "prod", "hosts": ["shop.acme.com"]}]}""".formatted(owner, records));
    }

    static final String MAIL = """
            {"name": "@", "type": "MX", "value": "10 mail.acme.com"}, {"name": "@", "type": "TXT", "value": "v=spf1 mx ~all"}""";

    boolean run(Memory zone, String records, boolean apply, boolean prune) throws Exception {
        logs.clear();
        return new Dns(logs::add, provider -> host -> zone).run(targets("me", records), apply, prune);
    }

    boolean logged(String text) {
        return logs.stream().anyMatch(l -> l.contains(text));
    }

    @Test
    void it_only_shows_the_difference_until_asked() throws Exception {
        var zone = new Memory().with("acme.com", "TXT", "theirs=1");
        assertTrue(run(zone, MAIL, false, false));
        assertEquals(1, zone.records.size());
        assertTrue(logged("+  acme.com MX 10 mail.acme.com") && logged("-Dmodux.apply"), logs.toString());

        run(zone, MAIL, true, false);
        assertEquals(List.of("acme.com MX 10 mail.acme.com", "acme.com TXT theirs=1", "acme.com TXT v=spf1 mx ~all"), zone.visible());
        assertEquals(2, zone.marks());

        run(zone, MAIL, true, false);
        assertEquals(5, zone.records.size(), "doing it again changes nothing");
        assertTrue(logged("nothing to do"), logs.toString());
    }

    @Test
    void somebody_elses_mail_is_not_touched_and_nothing_is_left_half_done() throws Exception {
        var zone = new Memory().with("acme.com", "MX", "1 smtp.example.net").with("acme.com", "TXT", "v=spf1 include:example.net ~all");
        var before = List.copyOf(zone.records);
        assertFalse(run(zone, MAIL + ", {\"name\": \"x\", \"type\": \"TXT\", \"value\": \"new\"}", true, true));
        assertEquals(before, zone.records);
        assertTrue(logged("CONFLICT with «acme.com MX 1 smtp.example.net»"), logs.toString());
    }

    @Test
    void a_new_value_replaces_only_the_one_modux_created() throws Exception {
        var zone = new Memory().with("acme.com", "TXT", "theirs=1");
        run(zone, MAIL, true, false);
        assertTrue(run(zone, MAIL.replace("mx ~all", "mx -all"), true, false));
        assertEquals(List.of("acme.com MX 10 mail.acme.com", "acme.com TXT theirs=1", "acme.com TXT v=spf1 mx -all"), zone.visible());
        assertEquals(2, zone.marks());
    }

    @Test
    void what_is_no_longer_declared_goes_only_when_asked_and_only_if_it_is_modux_s() throws Exception {
        var zone = new Memory().with("acme.com", "TXT", "theirs=1");
        run(zone, MAIL, true, false);
        run(zone, "", true, false);
        assertEquals(3, zone.visible().size());
        assertTrue(logged("-Dmodux.prune"), logs.toString());
        run(zone, "", true, true);
        assertEquals(List.of("acme.com TXT theirs=1"), zone.visible());
        assertEquals(0, zone.marks());
    }

    @Test
    void a_record_that_was_already_there_is_never_adopted() throws Exception {
        var zone = new Memory().with("acme.com", "MX", "10 mail.acme.com");
        run(zone, MAIL, true, false);
        run(zone, "", true, true);
        assertEquals(List.of("acme.com MX 10 mail.acme.com"), zone.visible());
    }

    @Test
    void another_system_s_records_are_somebody_else_s() throws Exception {
        var zone = new Memory();
        new Dns(logs::add, provider -> host -> zone).run(targets("other", MAIL), true, false);
        run(zone, "", true, true);
        assertEquals(2, zone.visible().size());
        assertEquals(2, zone.marks());
    }

    @Test
    void a_name_modux_pointed_and_somebody_changed_is_not_taken_back() throws Exception {
        var zone = new Memory();
        point(zone, "192.0.2.1");
        point(zone, "192.0.2.2");
        assertEquals(List.of("shop.acme.com A 192.0.2.2"), zone.visible(), "its own address, changed");
        run(zone, "", true, true);
        assertEquals(1, zone.visible().size(), "an address in use is no leftover");

        zone.records.removeIf(r -> r.type().equals("A"));
        zone.with("shop.acme.com", "A", "198.51.100.9");
        point(zone, "192.0.2.3");
        assertEquals(List.of("shop.acme.com A 198.51.100.9"), zone.visible());
    }

    /** What a deploy does with a host. */
    static void point(Memory zone, String address) throws Exception {
        DnsPlan.of(zone, "me", List.of(DnsRecord.of("shop.acme.com", "A", address)), java.util.Set.of(), false).apply(false);
    }

    @Test
    void a_cname_admits_no_neighbours() throws Exception {
        var zone = new Memory().with("www.acme.com", "TXT", "theirs");
        assertFalse(run(zone, "{\"name\": \"www\", \"type\": \"CNAME\", \"value\": \"x.example.net\"}", true, false));
        assertEquals(List.of("www.acme.com TXT theirs"), zone.visible());
    }

    @Test
    void the_same_value_written_differently_is_the_same() {
        assertTrue(DnsRecord.of("Acme.com.", "mx", "010  Mail.acme.com.").same(DnsRecord.of("acme.com", "MX", "10 mail.acme.com")));
        var key = "v=DKIM1; p=" + "a".repeat(400) + "\"\\";
        assertEquals(key, DnsRecord.of("k.acme.com", "TXT", DnsRecord.quoted(key)).value());
        assertTrue(DnsRecord.of("a.b", "AAAA", "2001:DB8::1").same(DnsRecord.of("a.b", "AAAA", "2001:db8:0:0:0:0:0:1")));
    }

    @Test
    void the_provider_is_the_environment_s_or_the_closest_domain_s() throws Exception {
        var targets = targets("me", "");
        var none = new ObjectMapper().readTree("{}");
        assertEquals("NETLIFY", Dns.providerOf("a.b.acme.com", targets, none).orElseThrow());
        assertEquals("HETZNER", Dns.providerOf("a.acme.com", targets, new ObjectMapper().readTree("{\"dnsProvider\": \"HETZNER\"}")).orElseThrow());
        assertTrue(Dns.providerOf("a.other.com", targets, none).isEmpty());
    }
}
