package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The DNS providers modux writes to, one record at a time ({@link DnsZone}). The credentials come
 * from the environment, never from the model: NETLIFY_AUTH_TOKEN, CLOUDFLARE_API_TOKEN,
 * HCLOUD_TOKEN (Hetzner, the Cloud API that now hosts its DNS), GODADDY_API_KEY + GODADDY_API_SECRET.
 */
public final class DnsProviders {

    /** Short, so a change is seen soon. */
    private static final int TTL = 300;

    private DnsProviders() {}

    /** Finds the zone that serves a host. */
    public interface DnsProvider {
        DnsZone zoneOf(String host) throws IOException, InterruptedException;
    }

    /** The provider named in the model, or empty with the reason when it cannot work here. */
    public static DnsProvider forName(String name, Function<String, String> env) {
        return switch (name.trim().toUpperCase()) {
            case "NETLIFY" -> new Netlify("https://api.netlify.com/api/v1", required(env, "NETLIFY_AUTH_TOKEN"));
            case "CLOUDFLARE" -> new Cloudflare("https://api.cloudflare.com/client/v4", required(env, "CLOUDFLARE_API_TOKEN"));
            case "HETZNER" -> new Hetzner("https://api.hetzner.cloud/v1", required(env, "HCLOUD_TOKEN"));
            case "GODADDY" -> new GoDaddy("https://api.godaddy.com/v1",
                    required(env, "GODADDY_API_KEY"), required(env, "GODADDY_API_SECRET"));
            default -> throw new IllegalArgumentException("Unknown DNS provider: " + name
                    + " (NETLIFY, CLOUDFLARE, HETZNER or GODADDY)");
        };
    }

    private static String required(Function<String, String> env, String variable) {
        var value = env.apply(variable);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing environment variable " + variable + " to update the DNS");
        }
        return value;
    }

    static String recordType(String address) {
        if (address.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return "A";
        if (address.contains(":")) return "AAAA";
        return "CNAME";
    }

    /** The zones a host may live in, longest first: a.b.example.com → b.example.com, example.com. */
    static List<String> candidateZones(String host) {
        var labels = host.split("\\.");
        var zones = new ArrayList<String>();
        for (int i = 0; i + 1 < labels.length; i++) {
            zones.add(String.join(".", java.util.Arrays.copyOfRange(labels, i, labels.length)));
        }
        return zones;
    }

    static String relative(String host, String zone) {
        return host.equals(zone) ? "@" : host.substring(0, host.length() - zone.length() - 1);
    }

    /** A small JSON-over-HTTP client shared by the providers. */
    abstract static class Api implements DnsProvider {
        static final ObjectMapper JSON = new ObjectMapper();
        final HttpClient http = HttpClient.newHttpClient();
        final String base;

        Api(String base) {
            this.base = base.replaceAll("/+$", "");
        }

        abstract Map<String, String> auth();

        JsonNode call(String method, String path, Object body) throws IOException, InterruptedException {
            var request = HttpRequest.newBuilder(URI.create(base + path))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json");
            auth().forEach(request::header);
            request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) return null;
            if (response.statusCode() >= 300) {
                throw new IOException(method + " " + path + " → " + response.statusCode() + ": "
                        + response.body().substring(0, Math.min(300, response.body().length())));
            }
            return response.body().isBlank() ? JSON.nullNode() : JSON.readTree(response.body());
        }

        /** A call whose 404 is a failure, not «there is none». */
        JsonNode must(String method, String path, Object body) throws IOException, InterruptedException {
            var answer = call(method, path, body);
            if (answer == null) throw new IOException(method + " " + path + " → 404");
            return answer;
        }

        static String enc(String value) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
    }

    /** Netlify DNS (the zones of netlify.com sites and domains). */
    static final class Netlify extends Api {
        private final String token;

        Netlify(String base, String token) {
            super(base);
            this.token = token;
        }

        @Override
        Map<String, String> auth() {
            return Map.of("Authorization", "Bearer " + token);
        }

        @Override
        public DnsZone zoneOf(String host) throws IOException, InterruptedException {
            var zones = must("GET", "/dns_zones", null);
            for (var candidate : candidateZones(host)) {
                for (var z : zones) {
                    if (candidate.equals(z.path("name").asText())) return zone(candidate, "/dns_zones/" + z.path("id").asText() + "/dns_records");
                }
            }
            throw new IOException("No Netlify zone serves " + host);
        }

        private DnsZone zone(String zone, String path) {
            return new DnsZone() {
                @Override
                public String name() {
                    return zone;
                }

                @Override
                public List<DnsRecord> at(String name) throws IOException, InterruptedException {
                    var out = new ArrayList<DnsRecord>();
                    for (var r : must("GET", path, null)) {
                        if (!name.equalsIgnoreCase(r.path("hostname").asText())) continue;
                        out.add(DnsRecord.read(name, r.path("type").asText(), prioritized(r, r.path("value").asText()), r.path("id").asText()));
                    }
                    return out;
                }

                @Override
                public void add(DnsRecord r) throws IOException, InterruptedException {
                    var body = new HashMap<String, Object>(Map.of("type", r.type(), "hostname", r.name(), "value", r.target(), "ttl", TTL));
                    if ("MX".equals(r.type())) body.put("priority", r.priority());
                    must("POST", path, body);
                }

                @Override
                public void remove(DnsRecord r) throws IOException, InterruptedException {
                    must("DELETE", path + "/" + r.id(), null);
                }
            };
        }
    }

    /** Cloudflare, never proxied: the ingress terminates TLS with its own certificate. */
    static final class Cloudflare extends Api {
        private final String token;

        Cloudflare(String base, String token) {
            super(base);
            this.token = token;
        }

        @Override
        Map<String, String> auth() {
            return Map.of("Authorization", "Bearer " + token);
        }

        @Override
        public DnsZone zoneOf(String host) throws IOException, InterruptedException {
            for (var candidate : candidateZones(host)) {
                var found = call("GET", "/zones?name=" + enc(candidate), null);
                if (found != null && found.path("result").size() > 0) {
                    return zone(candidate, "/zones/" + found.path("result").get(0).path("id").asText() + "/dns_records");
                }
            }
            throw new IOException("No Cloudflare zone serves " + host);
        }

        private DnsZone zone(String zone, String path) {
            return new DnsZone() {
                @Override
                public String name() {
                    return zone;
                }

                @Override
                public List<DnsRecord> at(String name) throws IOException, InterruptedException {
                    var out = new ArrayList<DnsRecord>();
                    for (var r : must("GET", path + "?name=" + enc(name) + "&per_page=100", null).path("result")) {
                        out.add(DnsRecord.read(name, r.path("type").asText(), prioritized(r, r.path("content").asText()), r.path("id").asText()));
                    }
                    return out;
                }

                @Override
                public void add(DnsRecord r) throws IOException, InterruptedException {
                    var body = new HashMap<String, Object>(Map.of("type", r.type(), "name", r.name(), "ttl", TTL,
                            "content", "TXT".equals(r.type()) ? DnsRecord.quoted(r.value()) : r.target()));
                    if ("MX".equals(r.type())) body.put("priority", r.priority());
                    if ("address".equals(r.purpose())) body.put("proxied", false);
                    must("POST", path, body);
                }

                @Override
                public void remove(DnsRecord r) throws IOException, InterruptedException {
                    must("DELETE", path + "/" + r.id(), null);
                }
            };
        }
    }

    /** Hetzner DNS through the Cloud API (zones and their RRSets). */
    static final class Hetzner extends Api {
        private final String token;

        Hetzner(String base, String token) {
            super(base);
            this.token = token;
        }

        @Override
        Map<String, String> auth() {
            return Map.of("Authorization", "Bearer " + token);
        }

        @Override
        public DnsZone zoneOf(String host) throws IOException, InterruptedException {
            for (var candidate : candidateZones(host)) {
                if (call("GET", "/zones/" + enc(candidate), null) != null) return zone(candidate, "/zones/" + enc(candidate) + "/rrsets");
            }
            throw new IOException("No Hetzner zone serves " + host);
        }

        private DnsZone zone(String zone, String path) {
            return new DnsZone() {
                @Override
                public String name() {
                    return zone;
                }

                @Override
                public List<DnsRecord> at(String name) throws IOException, InterruptedException {
                    var out = new ArrayList<DnsRecord>();
                    for (var set : must("GET", path + "?name=" + enc(relative(name, zone)) + "&per_page=50", null).path("rrsets")) {
                        for (var r : set.path("records")) out.add(DnsRecord.read(name, set.path("type").asText(), r.path("value").asText(), null));
                    }
                    return out;
                }

                /** The records of a name and type are one set: added to it, or the first of a new one. */
                @Override
                public void add(DnsRecord r) throws IOException, InterruptedException {
                    var records = List.of(Map.of("value", written(r)));
                    if (at(r.name()).stream().anyMatch(e -> e.type().equals(r.type()))) {
                        must("POST", set(r) + "/actions/add_records", Map.of("records", records));
                    } else {
                        must("POST", path, Map.of("name", relative(r.name(), zone), "type", r.type(), "ttl", TTL, "records", records));
                    }
                }

                @Override
                public void remove(DnsRecord r) throws IOException, InterruptedException {
                    must("POST", set(r) + "/actions/remove_records", Map.of("records", List.of(Map.of("value", r.raw()))));
                }

                private String set(DnsRecord r) {
                    return path + "/" + enc(relative(r.name(), zone)) + "/" + r.type();
                }

                private String written(DnsRecord r) {
                    return switch (r.type()) {
                        case "TXT" -> DnsRecord.quoted(r.value());
                        case "CNAME", "MX" -> r.value() + ".";
                        default -> r.value();
                    };
                }
            };
        }
    }

    /**
     * GoDaddy adds one record, but it only removes or rewrites all those of a name and type at once.
     * So one that has neighbours stays; only modux's own marks are rewritten.
     */
    static final class GoDaddy extends Api {
        private static final List<String> TYPES = List.of("A", "AAAA", "CNAME", "MX", "TXT");
        private final String key;
        private final String secret;

        GoDaddy(String base, String key, String secret) {
            super(base);
            this.key = key;
            this.secret = secret;
        }

        @Override
        Map<String, String> auth() {
            return Map.of("Authorization", "sso-key " + key + ":" + secret);
        }

        @Override
        public DnsZone zoneOf(String host) throws IOException, InterruptedException {
            for (var candidate : candidateZones(host)) {
                if (call("GET", "/domains/" + enc(candidate), null) != null) return zone(candidate, "/domains/" + enc(candidate) + "/records");
            }
            throw new IOException("No GoDaddy domain serves " + host);
        }

        private DnsZone zone(String zone, String path) {
            return new DnsZone() {
                @Override
                public String name() {
                    return zone;
                }

                @Override
                public List<DnsRecord> at(String name) throws IOException, InterruptedException {
                    var out = new ArrayList<DnsRecord>();
                    for (var type : TYPES) {
                        var found = call("GET", path + "/" + type + "/" + enc(relative(name, zone)), null);
                        if (found == null) continue;
                        // what a parked domain answers: relative to the domain when it is just «@»
                        for (var r : found) {
                            var data = r.path("data").asText();
                            out.add(DnsRecord.read(name, type, prioritized(type, r, "CNAME".equals(type) && "@".equals(data) ? zone : data), null));
                        }
                    }
                    return out;
                }

                @Override
                public void add(DnsRecord r) throws IOException, InterruptedException {
                    var body = new HashMap<String, Object>(Map.of("type", r.type(), "name", relative(r.name(), zone), "data", r.target(), "ttl", 600));
                    if ("MX".equals(r.type())) body.put("priority", r.priority());
                    must("PATCH", path, List.of(body));
                }

                @Override
                public boolean removable(DnsRecord r, List<DnsRecord> neighbours) {
                    return neighbours.stream().filter(n -> n.type().equals(r.type())).count() <= 1;
                }

                @Override
                public void remove(DnsRecord r) throws IOException, InterruptedException {
                    var set = path + "/" + r.type() + "/" + enc(relative(r.name(), zone));
                    var now = must("GET", set, null);
                    var rest = new ArrayList<JsonNode>();
                    now.forEach(n -> {
                        if (!r.raw().equals(prioritized(r.type(), n, n.path("data").asText()))) rest.add(n);
                    });
                    if (rest.size() == now.size()) return; // gone already
                    if (rest.isEmpty()) {
                        must("DELETE", set, null);
                    } else if (r.name().equals(DnsPlan.ledger(this))) {
                        must("PUT", set, rest);
                    } else {
                        throw new IOException(r + " has neighbours that are not modux's: remove it by hand");
                    }
                }
            };
        }
    }

    /** The priority of an MX comes apart from its host. */
    private static String prioritized(JsonNode record, String value) {
        return prioritized(record.path("type").asText(), record, value);
    }

    private static String prioritized(String type, JsonNode record, String value) {
        return "MX".equals(type) ? record.path("priority").asInt() + " " + value : value;
    }
}
