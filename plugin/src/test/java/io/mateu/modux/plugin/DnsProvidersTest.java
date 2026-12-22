package io.mateu.modux.plugin;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Each provider against a fake of its API: the calls it makes to point a host at an address. */
class DnsProvidersTest {

    HttpServer server;
    final List<String> calls = new ArrayList<>();

    /** Answers by "METHOD path" (query included); unknown requests get a 404. */
    String start(Map<String, String> answers) throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            var key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add(key + (body.isBlank() ? "" : " " + body));
            var answer = answers.get(key);
            var bytes = (answer == null ? "{}" : answer).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer == null ? 404 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    static DnsRecord a(String name, String address) {
        return DnsRecord.of(name, "A", address);
    }

    void called(String start, String... parts) {
        assertTrue(calls.stream().anyMatch(c -> c.startsWith(start) && java.util.Arrays.stream(parts).allMatch(c::contains)), calls.toString());
    }

    @Test
    void netlify_reads_adds_and_removes_one_record() throws Exception {
        var base = start(Map.of(
                "GET /dns_zones", "[{\"id\":\"z1\",\"name\":\"acme.com\"}]",
                "GET /dns_zones/z1/dns_records", """
                        [{"id":"r1","hostname":"acme.com","type":"MX","value":"mail.acme.com","priority":10},
                         {"id":"r2","hostname":"other.acme.com","type":"A","value":"1.1.1.1"}]""",
                "DELETE /dns_zones/z1/dns_records/r1", "",
                "POST /dns_zones/z1/dns_records", "{}"));
        var zone = new DnsProviders.Netlify(base, "t").zoneOf("app.acme.com");
        assertEquals("acme.com", zone.name());
        var there = zone.at("acme.com");
        assertEquals(List.of("10 mail.acme.com"), there.stream().map(DnsRecord::value).toList());
        zone.add(DnsRecord.of("acme.com", "MX", "20 mail2.acme.com."));
        called("POST /dns_zones/z1/dns_records", "\"value\":\"mail2.acme.com\"", "\"priority\":20", "\"hostname\":\"acme.com\"");
        zone.remove(there.get(0));
        assertEquals(1, calls.stream().filter(c -> c.startsWith("DELETE")).count(), calls.toString());
    }

    @Test
    void cloudflare_finds_the_zone_by_suffix_and_never_proxies() throws Exception {
        var base = start(Map.of(
                "GET /zones?name=ec1.acme.com", "{\"result\":[]}",
                "GET /zones?name=acme.com", "{\"result\":[{\"id\":\"cz\"}]}",
                "GET /zones/cz/dns_records?name=acme.com&per_page=100",
                "{\"result\":[{\"id\":\"t1\",\"type\":\"TXT\",\"content\":\"\\\"v=spf1 mx ~all\\\"\"}]}",
                "DELETE /zones/cz/dns_records/t1", "{}",
                "POST /zones/cz/dns_records", "{\"success\":true}"));
        var zone = new DnsProviders.Cloudflare(base, "t").zoneOf("ec1.acme.com");
        zone.add(a("app.ec1.acme.com", "10.0.0.1"));
        called("POST /zones/cz/dns_records", "\"proxied\":false", "\"name\":\"app.ec1.acme.com\"");
        zone.add(DnsRecord.of("acme.com", "TXT", "hello"));
        called("POST /zones/cz/dns_records", "\"content\":\"\\\"hello\\\"\"");
        var spf = zone.at("acme.com").get(0);
        assertEquals("v=spf1 mx ~all", spf.value());
        zone.remove(spf);
        called("DELETE /zones/cz/dns_records/t1");
    }

    @Test
    void hetzner_adds_to_the_set_that_is_there_and_never_sets_it() throws Exception {
        var base = start(Map.of(
                "GET /zones/acme.com", "{\"zone\":{\"name\":\"acme.com\"}}",
                "GET /zones/acme.com/rrsets?name=%40&per_page=50",
                "{\"rrsets\":[{\"type\":\"TXT\",\"records\":[{\"value\":\"\\\"theirs\\\"\"}]}]}",
                "GET /zones/acme.com/rrsets?name=app&per_page=50", "{\"rrsets\":[]}",
                "POST /zones/acme.com/rrsets", "{}",
                "POST /zones/acme.com/rrsets/%40/TXT/actions/add_records", "{}",
                "POST /zones/acme.com/rrsets/%40/TXT/actions/remove_records", "{}"));
        var zone = new DnsProviders.Hetzner(base, "t").zoneOf("app.acme.com");
        zone.add(DnsRecord.of("acme.com", "TXT", "ours"));
        called("POST /zones/acme.com/rrsets/%40/TXT/actions/add_records", "ours");
        zone.add(a("app.acme.com", "2.2.2.2"));
        called("POST /zones/acme.com/rrsets ", "\"name\":\"app\"", "2.2.2.2");
        zone.remove(zone.at("acme.com").get(0));
        called("POST /zones/acme.com/rrsets/%40/TXT/actions/remove_records", "{\"value\":\"\\\"theirs\\\"\"}");
        assertTrue(calls.stream().noneMatch(c -> c.contains("set_records")), calls.toString());
    }

    @Test
    void godaddy_adds_with_a_patch_and_does_not_rewrite_the_neighbours() throws Exception {
        var base = start(Map.of(
                "GET /domains/acme.com", "{\"domain\":\"acme.com\"}",
                "GET /domains/acme.com/records/TXT/%40", "[{\"data\":\"ours\",\"ttl\":600},{\"data\":\"theirs\",\"ttl\":600}]",
                "GET /domains/acme.com/records/CNAME/shop", "[{\"data\":\"lb.example.net\"}]",
                "DELETE /domains/acme.com/records/CNAME/shop", "",
                "PATCH /domains/acme.com/records", ""));
        var zone = new DnsProviders.GoDaddy(base, "k", "s").zoneOf("acme.com");
        zone.add(DnsRecord.of("shop.acme.com", "CNAME", "lb.example.net"));
        called("PATCH /domains/acme.com/records", "\"name\":\"shop\"", "lb.example.net");
        var texts = zone.at("acme.com");
        assertEquals(false, zone.removable(texts.get(0), texts));
        assertThrows(java.io.IOException.class, () -> zone.remove(texts.get(0)));
        zone.remove(zone.at("shop.acme.com").get(0));
        called("DELETE /domains/acme.com/records/CNAME/shop");
        assertTrue(calls.stream().noneMatch(c -> c.startsWith("PUT")), calls.toString());
    }

    @Test
    void the_credentials_come_from_the_environment_and_their_absence_is_explained() {
        Function<String, String> none = name -> null;
        var e = assertThrows(IllegalStateException.class, () -> DnsProviders.forName("netlify", none));
        assertTrue(e.getMessage().contains("NETLIFY_AUTH_TOKEN"));
        assertThrows(IllegalArgumentException.class, () -> DnsProviders.forName("route66", none));
    }

    @Test
    void the_record_type_follows_the_address() {
        assertEquals("A", DnsProviders.recordType("135.181.84.98"));
        assertEquals("AAAA", DnsProviders.recordType("2a01:4f9::1"));
        assertEquals("CNAME", DnsProviders.recordType("lb.example.net"));
        assertEquals(List.of("a.b.acme.com", "b.acme.com", "acme.com"), DnsProviders.candidateZones("a.b.acme.com"));
        assertEquals("@", DnsProviders.relative("acme.com", "acme.com"));
        assertEquals("shop", DnsProviders.relative("shop.acme.com", "acme.com"));
    }
}
